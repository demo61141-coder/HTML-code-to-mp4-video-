package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.studioDataStore: DataStore<Preferences> by preferencesDataStore(name = "html2mp4_studio_prefs")

data class StudioPreferences(
    val defaultResolution: RenderResolution = RenderResolution.HD_720P,
    val defaultFps: Int = 24,
    val defaultStitchMode: StitchMode = StitchMode.MERGE_SINGLE
)

class SettingsAndHistoryStore(private val context: Context) {

    val preferencesFlow: Flow<StudioPreferences> = context.studioDataStore.data.map { prefs ->
        StudioPreferences(
            defaultResolution = RenderResolution.fromId(prefs[KEY_RESOLUTION]),
            defaultFps = prefs[KEY_FPS] ?: 24,
            defaultStitchMode = StitchMode.fromId(prefs[KEY_STITCH_MODE])
        )
    }

    val exportsHistoryFlow: Flow<List<ExportedVideoRecord>> = context.studioDataStore.data.map { prefs ->
        parseRecords(prefs[KEY_EXPORTS_JSON])
    }

    suspend fun savePreferences(
        resolution: RenderResolution,
        fps: Int,
        stitchMode: StitchMode
    ) {
        context.studioDataStore.edit { prefs ->
            prefs[KEY_RESOLUTION] = resolution.id
            prefs[KEY_FPS] = fps
            prefs[KEY_STITCH_MODE] = stitchMode.id
        }
    }

    suspend fun addExportedRecords(newRecords: List<ExportedVideoRecord>) {
        if (newRecords.isEmpty()) return
        context.studioDataStore.edit { prefs ->
            val current = parseRecords(prefs[KEY_EXPORTS_JSON]).toMutableList()
            val merged = (newRecords + current)
                .distinctBy { it.id }
                .take(50)
            prefs[KEY_EXPORTS_JSON] = serializeRecords(merged)
        }
    }

    suspend fun deleteExportedRecord(id: String) {
        context.studioDataStore.edit { prefs ->
            val remaining = parseRecords(prefs[KEY_EXPORTS_JSON]).filterNot { it.id == id }
            prefs[KEY_EXPORTS_JSON] = serializeRecords(remaining)
        }
    }

    private fun parseRecords(json: String?): List<ExportedVideoRecord> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(json)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    add(
                        ExportedVideoRecord(
                            id = obj.optString("id"),
                            fileName = obj.optString("fileName"),
                            contentUri = obj.optString("contentUri"),
                            relativePath = obj.optString("relativePath"),
                            durationSec = obj.optDouble("durationSec", 0.0),
                            renderTimeMs = obj.optLong("renderTimeMs", 0L),
                            width = obj.optInt("width", 1280),
                            height = obj.optInt("height", 720),
                            fps = obj.optInt("fps", 24),
                            fileSizeBytes = obj.optLong("fileSizeBytes", 0L),
                            clipCount = obj.optInt("clipCount", 1),
                            createdAtMs = obj.optLong("createdAtMs", 0L)
                        )
                    )
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun serializeRecords(records: List<ExportedVideoRecord>): String {
        val array = JSONArray()
        for (record in records) {
            array.put(
                JSONObject().apply {
                    put("id", record.id)
                    put("fileName", record.fileName)
                    put("contentUri", record.contentUri)
                    put("relativePath", record.relativePath)
                    put("durationSec", record.durationSec)
                    put("renderTimeMs", record.renderTimeMs)
                    put("width", record.width)
                    put("height", record.height)
                    put("fps", record.fps)
                    put("fileSizeBytes", record.fileSizeBytes)
                    put("clipCount", record.clipCount)
                    put("createdAtMs", record.createdAtMs)
                }
            )
        }
        return array.toString()
    }

    companion object {
        private val KEY_RESOLUTION = stringPreferencesKey("default_resolution")
        private val KEY_FPS = intPreferencesKey("default_fps")
        private val KEY_STITCH_MODE = stringPreferencesKey("default_stitch_mode")
        private val KEY_EXPORTS_JSON = stringPreferencesKey("exports_history_json")
    }
}
