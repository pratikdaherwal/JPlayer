package com.pratikprojects.jplayer

import android.net.Uri
import java.io.File
import java.util.Locale

data class VideoItem(
    val id: Long,
    val uri: Uri,
    val title: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    val filePath: String = ""
) {
    fun formattedDuration(): String {
        if (durationMs <= 0L) return "00:00"
        val totalSeconds = durationMs / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }
}

sealed interface FileNode {
    val file: File
    val name: String

    data class DirectoryNode(
        override val file: File,
        override val name: String,
        val subFolderCount: Int,
        val videoFileCount: Int
    ) : FileNode

    data class VideoFileNode(
        override val file: File,
        override val name: String,
        val uri: Uri,
        val sizeBytes: Long,
        val lastModifiedMs: Long
    ) : FileNode {
        fun formattedSize(): String {
            val mb = sizeBytes / (1024.0 * 1024.0)
            return if (mb >= 1024.0) {
                String.format(Locale.US, "%.2f GB", mb / 1024.0)
            } else {
                String.format(Locale.US, "%.1f MB", mb)
            }
        }
    }
}

data class WatchHistoryEntry(
    val uri: Uri,
    val title: String,
    val positionMs: Long,
    val durationMs: Long,
    val lastWatchedTimestamp: Long
) {
    fun progressPercent(): Int {
        if (durationMs <= 0L) return 0
        return ((positionMs.toFloat() / durationMs.toFloat()) * 100).toInt().coerceIn(0, 100)
    }
}

data class VideoZoomState(
    val scale: Float = 1.0f,
    val translationX: Float = 0f,
    val translationY: Float = 0f,
    val resizeModeIndex: Int = 0
)

