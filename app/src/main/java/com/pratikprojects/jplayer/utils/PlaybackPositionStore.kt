package com.pratikprojects.jplayer.utils

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import com.pratikprojects.jplayer.VideoZoomState
import com.pratikprojects.jplayer.WatchHistoryEntry
import org.json.JSONArray
import org.json.JSONObject

class PlaybackPositionStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    fun savePosition(uri: Uri, positionMs: Long, durationMs: Long, title: String = "") {
        if (durationMs <= 0L || positionMs < MIN_SAVE_THRESHOLD_MS) return

        val key = uri.toString()
        val completionRatio = positionMs.toFloat() / durationMs.toFloat()

        prefs.edit {
            if (completionRatio >= COMPLETION_RESET_RATIO) {
                remove(key)
            } else {
                putLong(key, positionMs)
            }
        }

        val resolvedTitle = title.ifBlank {
            uri.lastPathSegment?.substringAfterLast('/') ?: "Video"
        }
        upsertHistoryEntry(
            WatchHistoryEntry(
                uri = uri,
                title = resolvedTitle,
                positionMs = if (completionRatio >= COMPLETION_RESET_RATIO) 0L else positionMs,
                durationMs = durationMs,
                lastWatchedTimestamp = System.currentTimeMillis()
            )
        )
    }

    fun getSavedPosition(uri: Uri): Long {
        return prefs.getLong(uri.toString(), 0L).coerceAtLeast(0L)
    }

    fun clearPosition(uri: Uri) {
        prefs.edit {
            remove(uri.toString())
        }
    }

    fun getWatchHistory(): List<WatchHistoryEntry> {
        val rawJson = prefs.getString(KEY_HISTORY_LIST, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(rawJson)
            val result = mutableListOf<WatchHistoryEntry>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                result.add(
                    WatchHistoryEntry(
                        uri = Uri.parse(obj.getString("uri")),
                        title = obj.optString("title", "Video"),
                        positionMs = obj.optLong("positionMs", 0L),
                        durationMs = obj.optLong("durationMs", 0L),
                        lastWatchedTimestamp = obj.optLong("lastWatched", 0L)
                    )
                )
            }
            result.take(MAX_HISTORY_ITEMS)
        }.getOrDefault(emptyList())
    }

    private fun upsertHistoryEntry(entry: WatchHistoryEntry) {
        val currentList = getWatchHistory()
            .filterNot { it.uri.toString() == entry.uri.toString() }
            .toMutableList()

        currentList.add(0, entry)
        val trimmed = currentList.take(MAX_HISTORY_ITEMS)

        val jsonArray = JSONArray()
        for (item in trimmed) {
            val obj = JSONObject().apply {
                put("uri", item.uri.toString())
                put("title", item.title)
                put("positionMs", item.positionMs)
                put("durationMs", item.durationMs)
                put("lastWatched", item.lastWatchedTimestamp)
            }
            jsonArray.put(obj)
        }

        prefs.edit {
            putString(KEY_HISTORY_LIST, jsonArray.toString())
        }
    }

    fun saveZoomState(uri: Uri, state: VideoZoomState) {
        val key = "$KEY_ZOOM_PREFIX$uri"
        val json = JSONObject().apply {
            put("scale", state.scale.toDouble())
            put("tx", state.translationX.toDouble())
            put("ty", state.translationY.toDouble())
            put("resizeModeIndex", state.resizeModeIndex)
        }
        prefs.edit {
            putString(key, json.toString())
        }
    }

    fun getZoomState(uri: Uri): VideoZoomState {
        val raw = prefs.getString("$KEY_ZOOM_PREFIX$uri", null) ?: return VideoZoomState()
        return runCatching {
            val obj = JSONObject(raw)
            VideoZoomState(
                scale = obj.optDouble("scale", 1.0).toFloat().coerceIn(0.5f, 4.0f),
                translationX = obj.optDouble("tx", 0.0).toFloat(),
                translationY = obj.optDouble("ty", 0.0).toFloat(),
                resizeModeIndex = obj.optInt("resizeModeIndex", 0)
            )
        }.getOrDefault(VideoZoomState())
    }


    companion object {
        private const val PREFS_NAME = "jplayer_playback_positions"
        private const val KEY_HISTORY_LIST = "watch_history_v1"
        private const val MIN_SAVE_THRESHOLD_MS = 2_000L
        private const val COMPLETION_RESET_RATIO = 0.95f
        private const val MAX_HISTORY_ITEMS = 10
        private const val KEY_ZOOM_PREFIX = "zoom_state_"
    }
}
