package com.alif.downloader.engine

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.alif.downloader.data.LocalMediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object MediaLibraryScanner {

    suspend fun scanDeviceMedia(context: Context): List<LocalMediaItem> = withContext(Dispatchers.IO) {
        val items = mutableListOf<LocalMediaItem>()
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

        // Scan Audio
        runCatching {
            val audioUri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            val projection = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.DISPLAY_NAME,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.SIZE,
                MediaStore.Audio.Media.DATE_ADDED,
                MediaStore.Audio.Media.ALBUM_ID
            )
            context.contentResolver.query(
                audioUri,
                projection,
                "${MediaStore.Audio.Media.SIZE} > 0",
                null,
                "${MediaStore.Audio.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)

                var count = 0
                while (cursor.moveToNext() && count < 100) {
                    val id = cursor.getLong(idCol)
                    val displayName = cursor.getString(nameCol) ?: "Audio"
                    val title = cursor.getString(titleCol)?.takeIf { it.isNotBlank() } ?: displayName.substringBeforeLast('.')
                    val size = cursor.getLong(sizeCol)
                    val dateSec = cursor.getLong(dateCol)
                    val albumId = cursor.getLong(albumCol)
                    val ext = displayName.substringAfterLast('.', "MP3").uppercase()
                    val contentUri = ContentUris.withAppendedId(audioUri, id)
                    val artUri = ContentUris.withAppendedId(
                        Uri.parse("content://media/external/audio/albumart"),
                        albumId
                    )
                    items.add(
                        LocalMediaItem(
                            id = id,
                            title = title,
                            uri = contentUri,
                            isAudio = true,
                            sizeBytes = size,
                            format = ext,
                            dateLabel = dateFormat.format(Date(dateSec * 1000L)),
                            dateAddedSec = dateSec,
                            albumArtUri = artUri
                        )
                    )
                    count++
                }
            }
        }

        // Scan Video
        runCatching {
            val videoUri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            val projection = arrayOf(
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.TITLE,
                MediaStore.Video.Media.SIZE,
                MediaStore.Video.Media.DATE_ADDED
            )
            context.contentResolver.query(
                videoUri,
                projection,
                "${MediaStore.Video.Media.SIZE} > 0",
                null,
                "${MediaStore.Video.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.TITLE)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)

                var count = 0
                while (cursor.moveToNext() && count < 100) {
                    val id = cursor.getLong(idCol)
                    val displayName = cursor.getString(nameCol) ?: "Video"
                    val title = cursor.getString(titleCol)?.takeIf { it.isNotBlank() } ?: displayName.substringBeforeLast('.')
                    val size = cursor.getLong(sizeCol)
                    val dateSec = cursor.getLong(dateCol)
                    val ext = displayName.substringAfterLast('.', "MP4").uppercase()
                    val contentUri = ContentUris.withAppendedId(videoUri, id)
                    items.add(
                        LocalMediaItem(
                            id = id,
                            title = title,
                            uri = contentUri,
                            isAudio = false,
                            sizeBytes = size,
                            format = ext,
                            dateLabel = dateFormat.format(Date(dateSec * 1000L)),
                            dateAddedSec = dateSec,
                            albumArtUri = contentUri
                        )
                    )
                    count++
                }
            }
        }

        items.sortedByDescending { it.dateAddedSec }
    }
}
