package com.example.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.Keep
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

@Keep
data class ReleaseUpdateInfo(
    val tagName: String,
    val versionName: String,
    val releaseName: String,
    val releaseNotes: String,
    val htmlUrl: String
)

sealed class UpdateCheckOutcome {
    data object RepoNotConfigured : UpdateCheckOutcome()
    data class UpToDate(val currentVersion: String) : UpdateCheckOutcome()
    data class UpdateAvailable(val info: ReleaseUpdateInfo) : UpdateCheckOutcome()
    data class Error(val message: String) : UpdateCheckOutcome()
}

object ReleaseUpdateChecker {

    private const val PREFS_NAME = "kas_release_update_prefs"
    private const val KEY_LAST_AUTO_CHECK_MILLIS = "last_auto_check_millis"
    private val AUTO_CHECK_INTERVAL_MILLIS = TimeUnit.DAYS.toMillis(1)

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    fun configuredRepoSlug(): String = BuildConfig.RELEASE_REPO_SLUG.trim()

    fun isConfigured(): Boolean {
        val slug = configuredRepoSlug()
        return slug.isNotBlank() && slug.contains("/") && !slug.contains("placeholder", ignoreCase = true)
    }

    /**
     * Parses semver strings such as "v2.4.0", "2.4.1-rc1", "2.5" and returns > 0 if remote > current.
     */
    fun compareVersions(remoteRaw: String, currentRaw: String): Int {
        val remoteParts = parseSemverCore(remoteRaw)
        val currentParts = parseSemverCore(currentRaw)
        val maxLen = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r != c) return r.compareTo(c)
        }
        return 0
    }

    fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
        return compareVersions(remoteTag, currentVersion) > 0
    }

    private fun parseSemverCore(raw: String): List<Int> {
        val clean = raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
            .trim()
        if (clean.isBlank()) return listOf(0, 0, 0)
        return clean.split(".")
            .map { part -> part.filter { it.isDigit() }.toIntOrNull() ?: 0 }
            .ifEmpty { listOf(0, 0, 0) }
    }

    fun parseGitHubReleaseJson(jsonText: String): ReleaseUpdateInfo? {
        return runCatching {
            val obj = JSONObject(jsonText)
            val tag = obj.optString("tag_name", "").trim()
            if (tag.isBlank()) return@runCatching null
            val htmlUrl = obj.optString("html_url", "").trim()
            val name = obj.optString("name", tag).trim().ifBlank { tag }
            val body = obj.optString("body", "").trim()
            ReleaseUpdateInfo(
                tagName = tag,
                versionName = tag.removePrefix("v").removePrefix("V"),
                releaseName = name,
                releaseNotes = body.ifBlank { "Pembaruan versi $tag tersedia di GitHub Releases." },
                htmlUrl = htmlUrl
            )
        }.getOrNull()
    }

    suspend fun checkForUpdates(
        currentVersionName: String = BuildConfig.VERSION_NAME,
        repoSlug: String = configuredRepoSlug()
    ): UpdateCheckOutcome = withContext(Dispatchers.IO) {
        val cleanSlug = repoSlug.trim()
        if (cleanSlug.isBlank() || !cleanSlug.contains("/")) {
            return@withContext UpdateCheckOutcome.RepoNotConfigured
        }

        runCatching {
            val url = "https://api.github.com/repos/$cleanSlug/releases/latest"
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "KasKelas-Android/${BuildConfig.VERSION_NAME}")
                .build()

            client.newCall(request).execute().use { response ->
                when (response.code) {
                    in 200..299 -> {
                        val body = response.body?.string().orEmpty()
                        val info = parseGitHubReleaseJson(body)
                            ?: return@use UpdateCheckOutcome.Error("Format respons rilis tidak dikenali.")
                        if (isNewerVersion(info.tagName, currentVersionName)) {
                            UpdateCheckOutcome.UpdateAvailable(info)
                        } else {
                            UpdateCheckOutcome.UpToDate(currentVersionName)
                        }
                    }
                    404 -> UpdateCheckOutcome.Error("Belum ada rilis publik ditemukan di repositori ($cleanSlug).")
                    else -> UpdateCheckOutcome.Error("Gagal memeriksa pembaruan (HTTP ${response.code}).")
                }
            }
        }.getOrElse { err ->
            UpdateCheckOutcome.Error(err.localizedMessage ?: "Tidak dapat terhubung untuk memeriksa pembaruan.")
        }
    }

    /**
     * Auto-checks at most 1x per 24 hours and skips silently if RELEASE_REPO_SLUG is empty.
     */
    suspend fun autoCheckIfDue(context: Context): ReleaseUpdateInfo? {
        if (!isConfigured()) return null
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val lastCheck = prefs.getLong(KEY_LAST_AUTO_CHECK_MILLIS, 0L)
        if (now - lastCheck < AUTO_CHECK_INTERVAL_MILLIS) {
            return null
        }
        prefs.edit().putLong(KEY_LAST_AUTO_CHECK_MILLIS, now).apply()
        val outcome = checkForUpdates()
        return (outcome as? UpdateCheckOutcome.UpdateAvailable)?.info
    }

    fun openReleaseDownloadPage(context: Context, htmlUrl: String): Boolean {
        if (htmlUrl.isBlank()) return false
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(htmlUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
