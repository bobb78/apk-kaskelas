package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Persists the currently selected class ID in Jetpack DataStore Preferences.
 * Cached by canonical file path so Robolectric tests with distinct application contexts stay isolated.
 */
object ActiveClassStore {

    private val KEY_ACTIVE_KELAS_ID = longPreferencesKey("active_kelas_id")
    private val storesByPath = ConcurrentHashMap<String, DataStore<Preferences>>()

    private fun storeFor(context: Context): DataStore<Preferences> {
        val appContext = context.applicationContext ?: context
        val targetFile = File(appContext.filesDir, "datastore/active_class_prefs.preferences_pb")
        val canonicalKey = runCatching { targetFile.canonicalPath }.getOrDefault(targetFile.absolutePath)
        return storesByPath.getOrPut(canonicalKey) {
            targetFile.parentFile?.mkdirs()
            PreferenceDataStoreFactory.create(
                scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
                produceFile = { targetFile }
            )
        }
    }

    fun observeActiveClassId(context: Context): Flow<Long> {
        return storeFor(context).data
            .catch { err ->
                if (err is IOException) emit(emptyPreferences()) else throw err
            }
            .map { prefs ->
                (prefs[KEY_ACTIVE_KELAS_ID] ?: 1L).coerceAtLeast(1L)
            }
    }

    suspend fun getActiveClassIdSync(context: Context): Long {
        return observeActiveClassId(context).first()
    }

    suspend fun setActiveClassId(context: Context, kelasId: Long) {
        val validId = kelasId.coerceAtLeast(1L)
        storeFor(context).edit { prefs ->
            prefs[KEY_ACTIVE_KELAS_ID] = validId
        }
    }

    suspend fun resolveValidActiveClassId(context: Context, kelasDao: KelasDao): Long {
        val stored = getActiveClassIdSync(context)
        val existing = kelasDao.getClassById(stored)
        if (existing != null) return existing.id
        val firstClass = kelasDao.getAllClassesSync().firstOrNull()
        val fallbackId = firstClass?.id ?: 1L
        setActiveClassId(context, fallbackId)
        return fallbackId
    }
}
