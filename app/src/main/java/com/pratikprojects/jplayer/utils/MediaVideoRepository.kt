package com.pratikprojects.jplayer.utils

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.os.FileObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import com.pratikprojects.jplayer.FileNode
import com.pratikprojects.jplayer.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MediaVideoRepository(private val context: Context) {

    fun getInternalStorageRoot(): File = Environment.getExternalStorageDirectory()

    fun observeRecentVideos(): Flow<List<VideoItem>> = callbackFlow {
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)

        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                launch { trySend(queryAllVideosNewestFirst()) }
            }
        }

        context.contentResolver.registerContentObserver(collection, true, observer)
        trySend(queryAllVideosNewestFirst())

        awaitClose {
            context.contentResolver.unregisterContentObserver(observer)
        }
    }.flowOn(Dispatchers.IO)

    fun observeDirectory(directory: File): Flow<List<FileNode>> = callbackFlow {
        val eventMask = FileObserver.CREATE or
                FileObserver.DELETE or
                FileObserver.MOVED_TO or
                FileObserver.MOVED_FROM or
                FileObserver.CLOSE_WRITE or
                FileObserver.ATTRIB

        val fileObserver = object : FileObserver(directory, eventMask) {
            override fun onEvent(event: Int, path: String?) {
                if (path != null) {
                    val targetFile = File(directory, path)
                    if (targetFile.exists() && isSupportedVideoFile(targetFile)) {
                        MediaScannerConnection.scanFile(
                            context,
                            arrayOf(targetFile.absolutePath),
                            null,
                            null
                        )
                    }
                }
                launch { trySend(listDirectoryNodes(directory)) }
            }
        }

        fileObserver.startWatching()
        trySend(listDirectoryNodes(directory))

        awaitClose {
            fileObserver.stopWatching()
        }
    }.flowOn(Dispatchers.IO)

    suspend fun queryAllVideosNewestFirst(): List<VideoItem> = withContext(Dispatchers.IO) {
        val videos = mutableListOf<VideoItem>()
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)

        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.DATA
        )

        val sortOrder = "${MediaStore.Video.Media.DATE_ADDED} DESC"

        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                null,
                null,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
                val dataCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATA)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val title = cursor.getString(nameCol) ?: "Unknown Video"
                    val duration = cursor.getLong(durationCol)
                    val size = cursor.getLong(sizeCol)
                    val dateAdded = cursor.getLong(dateCol)
                    val path = cursor.getString(dataCol) ?: ""

                    val contentUri = ContentUris.withAppendedId(collection, id)
                    videos.add(
                        VideoItem(
                            id = id,
                            uri = contentUri,
                            title = title,
                            durationMs = duration,
                            sizeBytes = size,
                            dateAddedSec = dateAdded,
                            filePath = path
                        )
                    )
                }
            }
        }
        videos
    }

    private fun listDirectoryNodes(directory: File): List<FileNode> {
        val children = directory.listFiles() ?: return emptyList()

        val folders = mutableListOf<FileNode.DirectoryNode>()
        val videoFiles = mutableListOf<FileNode.VideoFileNode>()

        for (child in children) {
            if (child.name.startsWith(".")) continue

            if (child.isDirectory) {
                val subChildren = child.listFiles().orEmpty().filterNot { it.name.startsWith(".") }
                val subFolderCount = subChildren.count { it.isDirectory }
                val videoCount = subChildren.count { it.isFile && isSupportedVideoFile(it) }

                folders.add(
                    FileNode.DirectoryNode(
                        file = child,
                        name = child.name,
                        subFolderCount = subFolderCount,
                        videoFileCount = videoCount
                    )
                )
            } else if (child.isFile && isSupportedVideoFile(child)) {
                videoFiles.add(
                    FileNode.VideoFileNode(
                        file = child,
                        name = child.name,
                        uri = Uri.fromFile(child),
                        sizeBytes = child.length(),
                        lastModifiedMs = child.lastModified()
                    )
                )
            }
        }

        return folders.sortedBy { it.name.lowercase() } +
                videoFiles.sortedBy { it.name.lowercase() }
    }

    private fun isSupportedVideoFile(file: File): Boolean {
        val ext = file.extension.lowercase()
        return ext in SUPPORTED_VIDEO_EXTENSIONS
    }

    companion object {
        private val SUPPORTED_VIDEO_EXTENSIONS = setOf(
            "mp4", "mkv", "mov", "webm", "avi", "m4v", "3gp", "ts", "m2ts", "flv", "wmv"
        )
    }
}