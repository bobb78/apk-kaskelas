package com.example.diagnostics

import android.content.Context
import android.os.Build
import com.example.BuildConfig
import com.example.data.KasDatabase
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DiagnosticErrorEntry(
    val timestampMillis: Long,
    val source: String,
    val redactedMessage: String
)

data class TableCountInfo(
    val tableName: String,
    val rowCount: Long
)

data class DiagnosticsSnapshot(
    val collectedAtMillis: Long,
    val appVersionName: String,
    val appVersionCode: Int,
    val roomSchemaVersion: Int,
    val sqliteUserVersion: Int,
    val tableCounts: List<TableCountInfo>,
    val recentErrors: List<DiagnosticErrorEntry>
) {
    fun formatShareText(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        return buildString {
            appendLine("=== DIAGNOSTIK LOKAL KAS KELAS ===")
            appendLine("Aplikasi: v$appVersionName (build $appVersionCode)")
            appendLine("Skema Room: v$roomSchemaVersion (SQLite user_version: $sqliteUserVersion)")
            appendLine("Android API: ${Build.VERSION.SDK_INT} (${Build.MODEL ?: "Perangkat"})")
            appendLine("Waktu Pengambilan: ${fmt.format(Date(collectedAtMillis))}")
            appendLine()
            appendLine("Jumlah Baris Tabel (${tableCounts.size} tabel):")
            tableCounts.forEach { tc ->
                appendLine("- ${tc.tableName}: ${tc.rowCount}")
            }
            appendLine()
            appendLine("Catatan Error Terakhir (maks 50, PII teredaksi): ${recentErrors.size}")
            if (recentErrors.isEmpty()) {
                appendLine("- Tidak ada error tercatat.")
            } else {
                recentErrors.forEachIndexed { idx, entry ->
                    appendLine("${idx + 1}. [${fmt.format(Date(entry.timestampMillis))}] (${entry.source}) ${entry.redactedMessage}")
                }
            }
        }.trim()
    }
}

/**
 * Logger error lokal berkapasitas maks 50 entri terbaru dengan redaksi PII ketat
 * (tanpa nama siswa/pembayar, nominal Rp, nomor WA, email, atau token akses).
 */
object LocalDiagnosticsLogger {

    const val PREFS_NAME = "kas_diagnostics_prefs"
    private const val KEY_ERRORS_JSON = "recent_errors_json"
    const val MAX_ERROR_ENTRIES = 50

    val ALL_ROOM_TABLES = listOf(
        "kelas",
        "class_settings",
        "members",
        "transactions",
        "goals",
        "goal_contributions",
        "audit_log",
        "cash_opname",
        "book_lock_state",
        "matrix_holidays",
        "matrix_exemptions",
        "member_dues_overrides",
        "receipt_sequences",
        "member_contacts"
    )

    private val lock = Any()

    private val regexBearerToken = Regex("""(?i)\bBearer\s+[A-Za-z0-9._\-=/+]+""")
    private val regexGoogleToken = Regex("""\bya29\.[A-Za-z0-9._\-]+""")
    private val regexJsonToken = Regex("""(?i)"(?:access_token|refresh_token|token|password|secret)"\s*:\s*"[^"]*"""")
    private val regexEmail = Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""")
    private val regexWaPhone = Regex("""(?:\+?62|0062|0)[\s\-]?8[\d\s\-]{7,15}""")
    private val regexIntlPhone = Regex("""\+\d[\d\s\-]{7,15}""")
    private val regexMoney = Regex("""(?i)\b(?:rp|idr)\.?\s*-?[\d.,]+""")
    private val regexJsonPerson = Regex(
        """(?i)"(?:studentName|personName|guardianWaNumber|contributorName|treasurerNameLabel|presidentNameLabel|payer|nama|siswa|pembayar|wali)"\s*:\s*"[^"]*""""
    )
    private val regexKeyValPerson = Regex(
        """(?i)\b(?:siswa|pembayar|wali|nama|student|payer)\s*[:=]\s*[^\n,;\]\}]+"""
    )

    fun redactPii(raw: String): String {
        if (raw.isBlank()) return "(pesan kosong)"
        var cleaned = raw
            .replace(regexGoogleToken, "[TOKEN_TEREDAKSI]")
            .replace(regexBearerToken, "Bearer [TOKEN_TEREDAKSI]")
            .replace(regexJsonToken, "\"[RAHASIA_TEREDAKSI]\"")
            .replace(regexEmail, "[EMAIL_TEREDAKSI]")
            .replace(regexWaPhone, "[NO_WA_TEREDAKSI]")
            .replace(regexIntlPhone, "[NO_TELP_TEREDAKSI]")
            .replace(regexMoney, "[NOMINAL_TEREDAKSI]")
            .replace(regexJsonPerson, "\"[NAMA_TEREDAKSI]\"")
            .replace(regexKeyValPerson, "[IDENTITAS_TEREDAKSI]")
            .replace('\n', ' ')
            .replace('\r', ' ')
            .trim()
        if (cleaned.length > 280) {
            cleaned = cleaned.take(277) + "..."
        }
        return cleaned
    }

    fun logError(
        context: Context?,
        source: String,
        message: String,
        throwable: Throwable? = null
    ) {
        if (context == null) return
        val appCtx = context.applicationContext ?: return
        runCatching {
            val detail = buildString {
                append(message.trim())
                val tName = throwable?.javaClass?.simpleName
                val tMsg = throwable?.message?.takeIf { it.isNotBlank() }
                if (!tName.isNullOrBlank() && !message.contains(tName)) {
                    append(" [").append(tName)
                    if (!tMsg.isNullOrBlank()) {
                        append(": ").append(tMsg)
                    }
                    append("]")
                }
            }
            val safeSource = source.trim().ifBlank { "App" }.take(40)
            val entry = DiagnosticErrorEntry(
                timestampMillis = System.currentTimeMillis(),
                source = safeSource,
                redactedMessage = redactPii(detail)
            )
            synchronized(lock) {
                val existing = readEntriesLocked(appCtx).toMutableList()
                existing.add(0, entry)
                val trimmed = existing.take(MAX_ERROR_ENTRIES)
                writeEntriesLocked(appCtx, trimmed)
            }
        }
    }

    fun getRecentErrors(context: Context): List<DiagnosticErrorEntry> {
        val appCtx = context.applicationContext ?: context
        return synchronized(lock) {
            readEntriesLocked(appCtx)
        }
    }

    fun clear(context: Context) {
        val appCtx = context.applicationContext ?: context
        synchronized(lock) {
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_ERRORS_JSON)
                .apply()
        }
    }

    fun collectDiagnosticsReport(context: Context, database: KasDatabase): DiagnosticsSnapshot {
        val appCtx = context.applicationContext ?: context
        val db = database.openHelper.readableDatabase
        val sqliteUserVersion = runCatching {
            db.query("PRAGMA user_version").use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0) else 0
            }
        }.getOrDefault(0)

        val tableCounts = ALL_ROOM_TABLES.map { tableName ->
            val count = runCatching {
                db.query("SELECT COUNT(*) FROM `$tableName`").use { cursor ->
                    if (cursor.moveToFirst()) cursor.getLong(0) else 0L
                }
            }.getOrDefault(-1L)
            TableCountInfo(tableName = tableName, rowCount = count)
        }

        return DiagnosticsSnapshot(
            collectedAtMillis = System.currentTimeMillis(),
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
            roomSchemaVersion = KasDatabase.DATABASE_VERSION,
            sqliteUserVersion = sqliteUserVersion,
            tableCounts = tableCounts,
            recentErrors = getRecentErrors(appCtx)
        )
    }

    private fun readEntriesLocked(context: Context): List<DiagnosticErrorEntry> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ERRORS_JSON, null)
            .orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        DiagnosticErrorEntry(
                            timestampMillis = obj.optLong("ts", 0L),
                            source = obj.optString("src", "App"),
                            redactedMessage = redactPii(obj.optString("msg", ""))
                        )
                    )
                }
            }.take(MAX_ERROR_ENTRIES)
        }.getOrDefault(emptyList())
    }

    private fun writeEntriesLocked(context: Context, entries: List<DiagnosticErrorEntry>) {
        val arr = JSONArray()
        entries.take(MAX_ERROR_ENTRIES).forEach { entry ->
            arr.put(
                JSONObject().apply {
                    put("ts", entry.timestampMillis)
                    put("src", entry.source)
                    put("msg", entry.redactedMessage)
                }
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ERRORS_JSON, arr.toString())
            .apply()
    }
}
