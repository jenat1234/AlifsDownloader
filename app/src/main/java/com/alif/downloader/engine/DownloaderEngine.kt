package com.alif.downloader.engine

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.alif.downloader.data.MediaType
import com.alif.downloader.data.QualityOption
import com.alif.downloader.data.VideoPreview
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

data class DownloadResult(
    val title: String,
    val contentUri: Uri?,
    val filePath: String?,
    val fileSizeBytes: Long
)

object DownloaderEngine {

    fun detectPlatform(url: String): String {
        val u = url.lowercase()
        return when {
            "youtube.com" in u || "youtu.be" in u -> "YouTube"
            "instagram.com" in u -> "Instagram"
            "tiktok.com" in u -> "TikTok"
            "twitter.com" in u || "x.com" in u -> "Twitter / X"
            "facebook.com" in u || "fb.watch" in u -> "Facebook"
            "reddit.com" in u || "redd.it" in u -> "Reddit"
            else -> "Web Media"
        }
    }

    suspend fun fetchPreview(url: String): VideoPreview = withContext(Dispatchers.IO) {
        val request = YoutubeDLRequest(url).apply {
            addOption("--no-playlist")
            addOption("--skip-download")
        }
        val info = YoutubeDL.getInstance().getInfo(request)
        VideoPreview(
            url = url,
            title = info.title ?: "Untitled Media",
            uploader = info.uploader ?: detectPlatform(url),
            durationSec = info.duration,
            thumbnailUrl = info.thumbnail,
            platform = detectPlatform(url)
        )
    }

    suspend fun updateEngine(context: Context): String = withContext(Dispatchers.IO) {
        val status = YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel.NIGHTLY)
        when (status) {
            YoutubeDL.UpdateStatus.DONE -> "Engine updated to latest version!"
            YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> "Engine is already up to date."
            else -> "Update check finished."
        }
    }

    suspend fun download(
        context: Context,
        url: String,
        quality: QualityOption,
        processId: String,
        onProgress: (Float, String) -> Unit
    ): DownloadResult = withContext(Dispatchers.IO) {
        val workDir = File(context.getExternalFilesDir(null), "work/$processId").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }

        val platform = detectPlatform(url)
        try {
            runDownloadAttempt(url, workDir, quality, processId, extraArgs = null, onProgress = onProgress)
        } catch (firstError: Exception) {
            val msg = firstError.message.orEmpty()
            if (platform == "YouTube" && ("403" in msg || "Forbidden" in msg || "nsig" in msg)) {
                onProgress(0f, "Retrying YouTube client...")
                workDir.listFiles()?.forEach { it.deleteRecursively() }
                try {
                    runDownloadAttempt(
                        url = url,
                        workDir = workDir,
                        quality = quality,
                        processId = processId,
                        extraArgs = "youtube:player_client=android_vr,tv,android",
                        onProgress = onProgress
                    )
                } catch (_: Exception) {
                    // Nuclear fallback for YouTube: progressive format 18 (MP4)
                    workDir.listFiles()?.forEach { it.deleteRecursively() }
                    runDownloadAttempt(
                        url = url,
                        workDir = workDir,
                        quality = quality,
                        processId = processId,
                        extraArgs = "youtube:player_client=android_vr",
                        forceFormat = if (quality.mediaType == MediaType.VIDEO) "18/best[ext=mp4]/best" else null,
                        onProgress = onProgress
                    )
                }
            } else {
                throw firstError
            }
        }

        val outputFile = workDir.listFiles()
            ?.filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") }
            ?.maxByOrNull { it.length() }
            ?: throw IllegalStateException("Downloaded file not found.")

        val fileSize = outputFile.length()
        val published = publishToMediaStore(context, outputFile, quality.mediaType == MediaType.AUDIO)
        workDir.deleteRecursively()

        DownloadResult(
            title = outputFile.nameWithoutExtension,
            contentUri = published.first,
            filePath = published.second,
            fileSizeBytes = fileSize
        )
    }

    private fun runDownloadAttempt(
        url: String,
        workDir: File,
        quality: QualityOption,
        processId: String,
        extraArgs: String?,
        forceFormat: String? = null,
        onProgress: (Float, String) -> Unit
    ) {
        val request = YoutubeDLRequest(url).apply {
            addOption("-o", "${workDir.absolutePath}/%(title).80s.%(ext)s")
            addOption("--no-playlist")
            addOption("--windows-filenames")
            addOption("--concurrent-fragments", "5")
            addOption("--retries", "3")
            if (extraArgs != null) {
                addOption("--extractor-args", extraArgs)
            }

            if (forceFormat != null) {
                addOption("-f", forceFormat)
            } else {
                when (quality) {
                    QualityOption.AUDIO_MP3 -> {
                        addOption("-f", "bestaudio/best")
                        addOption("-x")
                        addOption("--audio-format", "mp3")
                        addOption("--audio-quality", "192K")
                    }
                    QualityOption.AUDIO_M4A -> {
                        addOption("-f", "bestaudio[ext=m4a]/bestaudio/best")
                    }
                    QualityOption.VIDEO_360 -> {
                        addOption("-f", "best[height<=360][ext=mp4]/bestvideo[height<=360][ext=mp4]+bestaudio[ext=m4a]/best[height<=360]/best")
                        addOption("--merge-output-format", "mp4")
                    }
                    QualityOption.VIDEO_480 -> {
                        addOption("-f", "bestvideo[height<=480][ext=mp4]+bestaudio[ext=m4a]/best[height<=480][ext=mp4]/best[height<=480]/best")
                        addOption("--merge-output-format", "mp4")
                    }
                    QualityOption.VIDEO_720 -> {
                        addOption("-f", "bestvideo[height<=720][ext=mp4]+bestaudio[ext=m4a]/best[height<=720][ext=mp4]/best[height<=720]/best")
                        addOption("--merge-output-format", "mp4")
                    }
                    QualityOption.VIDEO_1080 -> {
                        addOption("-f", "bestvideo[height<=1080][ext=mp4]+bestaudio[ext=m4a]/best[height<=1080][ext=mp4]/best[height<=1080]/best")
                        addOption("--merge-output-format", "mp4")
                    }
                    QualityOption.VIDEO_BEST -> {
                        addOption("-f", "bestvideo[ext=mp4]+bestaudio[ext=m4a]/best[ext=mp4]/best")
                        addOption("--merge-output-format", "mp4")
                    }
                }
            }
        }

        YoutubeDL.getInstance().execute(request, processId) { progress, _, line ->
            val pct = if (progress >= 0f) progress.coerceIn(0f, 100f) else 0f
            val cleanLine = if (pct > 0f) "${pct.toInt()}%" else line.take(36)
            onProgress(pct / 100f, cleanLine)
        }
    }

    private fun publishToMediaStore(
        context: Context,
        sourceFile: File,
        isAudio: Boolean
    ): Pair<Uri?, String?> {
        val ext = sourceFile.extension.lowercase()
        val mimeType = when (ext) {
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "webm" -> if (isAudio) "audio/webm" else "video/webm"
            else -> "video/mp4"
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val collection = if (isAudio) {
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            val relDir = if (isAudio) {
                "${Environment.DIRECTORY_MUSIC}/AlifsDownloader"
            } else {
                "${Environment.DIRECTORY_MOVIES}/AlifsDownloader"
            }

            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, sourceFile.name)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relDir)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }

            val uri = resolver.insert(collection, values)
            if (uri != null) {
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(out)
                    }
                }
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                return Pair(uri, "$relDir/${sourceFile.name}")
            }
        }

        val publicDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "AlifsDownloader"
        ).apply { mkdirs() }
        val dest = File(publicDir, sourceFile.name)
        sourceFile.copyTo(dest, overwrite = true)
        MediaScannerConnection.scanFile(context, arrayOf(dest.absolutePath), arrayOf(mimeType), null)
        return Pair(Uri.fromFile(dest), dest.absolutePath)
    }
}
