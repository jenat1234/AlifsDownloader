package com.alif.downloader.engine

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.alif.downloader.data.MediaType
import com.alif.downloader.data.QualityOption
import com.alif.downloader.data.VideoPreview
import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer

data class DownloadResult(
    val title: String,
    val contentUri: Uri?,
    val filePath: String?,
    val fileSizeBytes: Long
)

object DownloaderEngine {

    private const val CHROME_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    fun detectPlatform(url: String): String {
        val lower = url.lowercase()
        return when {
            "youtube.com" in lower || "youtu.be" in lower -> "YouTube"
            "facebook.com" in lower || "fb.watch" in lower -> "Facebook"
            "instagram.com" in lower -> "Instagram"
            "tiktok.com" in lower -> "TikTok"
            "twitter.com" in lower || "x.com" in lower -> "X / Twitter"
            else -> "Web Video"
        }
    }

    suspend fun fetchPreview(url: String): VideoPreview = withContext(Dispatchers.IO) {
        val platform = detectPlatform(url)
        val ytId = YouTubeFeedClient.extractVideoIdFromUrl(url)
        if (ytId != null) {
            val bundle = YouTubeFeedClient.fetchPlayerBundle(ytId)
            if (bundle != null) {
                return@withContext VideoPreview(
                    url = url,
                    title = bundle.title,
                    uploader = bundle.author,
                    durationSec = bundle.durationSec,
                    thumbnailUrl = bundle.thumbnailUrl,
                    platform = "YouTube"
                )
            }
        }

        val html = fetchHtml(url)
        val title = extractMeta(html, "og:title")
            ?: extractTitleTag(html)
            ?: "$platform Video"
        val thumb = extractMeta(html, "og:image")
        VideoPreview(
            url = url,
            title = title,
            uploader = platform,
            durationSec = 0,
            thumbnailUrl = thumb,
            platform = platform
        )
    }

    suspend fun updateEngine(context: Context): String = withContext(Dispatchers.IO) {
        "Native Muka-Style Engine active (zero yt-dlp required)"
    }

    suspend fun downloadMedia(
        context: Context,
        url: String,
        quality: QualityOption,
        processId: String,
        onProgress: (Float, String) -> Unit
    ): DownloadResult = withContext(Dispatchers.IO) {
        val workDir = File(context.cacheDir, "dl_$processId").apply { mkdirs() }
        try {
            val ytId = YouTubeFeedClient.extractVideoIdFromUrl(url)
            val isAudio = quality.mediaType == MediaType.AUDIO

            val outputFile: File = if (ytId != null) {
                downloadYouTubeNative(context, ytId, quality, workDir, onProgress)
            } else {
                downloadGenericSocialNative(url, workDir, onProgress)
            }

            val fileSize = outputFile.length()
            if (fileSize < 4096L) {
                throw IllegalStateException("Downloaded file is empty or invalid.")
            }

            val published = publishToMediaStore(context, outputFile, isAudio)
            DownloadResult(
                title = outputFile.nameWithoutExtension,
                contentUri = published.first,
                filePath = published.second,
                fileSizeBytes = fileSize
            )
        } finally {
            workDir.deleteRecursively()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun captureStreamsViaHeadlessWebView(context: Context, videoId: String): Pair<String?, String?> {
        var webView: WebView? = null
        withContext(Dispatchers.Main) {
            webView = WebView(context.applicationContext).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.userAgentString = CHROME_UA
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                        val reqUrl = request?.url?.toString()
                        if (AdBlocker.isAdUrl(reqUrl)) return AdBlocker.emptyResponse()
                        YouTubeFeedClient.capturePlayableUrl(videoId, reqUrl)
                        return super.shouldInterceptRequest(view, request)
                    }
                }
                loadUrl("https://m.youtube.com/watch?v=$videoId")
            }
        }
        try {
            withTimeoutOrNull(12_000L) {
                repeat(24) {
                    val (v, a) = YouTubeFeedClient.getCapturedStreams(videoId)
                    if (!v.isNullOrBlank() && !a.isNullOrBlank()) return@withTimeoutOrNull Unit
                    delay(500L)
                }
            }
        } finally {
            withContext(Dispatchers.Main) {
                webView?.stopLoading()
                webView?.destroy()
            }
        }
        return YouTubeFeedClient.getCapturedStreams(videoId)
    }

    private suspend fun downloadYouTubeNative(
        context: Context,
        videoId: String,
        quality: QualityOption,
        workDir: File,
        onProgress: (Float, String) -> Unit
    ): File {
        onProgress(0.05f, "Fetching stream...")

        // 1. Check if the live WebView player already captured streams for this video
        var (capturedVid, capturedAud) = YouTubeFeedClient.getCapturedStreams(videoId)
        val bundle = YouTubeFeedClient.fetchPlayerBundle(videoId)

        // 2. If Innertube returned nothing and nothing was captured yet, sniff via headless WebView
        if (bundle == null && capturedVid.isNullOrBlank() && capturedAud.isNullOrBlank()) {
            onProgress(0.06f, "Resolving via YouTube...")
            val sniffed = captureStreamsViaHeadlessWebView(context, videoId)
            capturedVid = sniffed.first
            capturedAud = sniffed.second
        }

        if (bundle == null && capturedVid.isNullOrBlank() && capturedAud.isNullOrBlank()) {
            throw IllegalStateException("Could not load video streams from YouTube.")
        }

        val safeTitle = sanitizeFileName(bundle?.title ?: "youtube_$videoId").ifBlank { "youtube_$videoId" }

        if (quality.mediaType == MediaType.AUDIO) {
            val audioUrl = bundle?.adaptiveAudioM4a?.firstOrNull()?.url ?: capturedAud
                ?: throw IllegalStateException("No audio stream available.")
            val ua = bundle?.adaptiveAudioM4a?.firstOrNull()?.userAgent ?: CHROME_UA
            val outFile = File(workDir, "$safeTitle.m4a")
            downloadStreamToFile(audioUrl, ua, outFile) { p ->
                onProgress(0.1f + p * 0.88f, "${(10 + p * 88).toInt()}%")
            }
            return outFile
        }

        if (bundle == null) {
            val vidUrl = capturedVid ?: throw IllegalStateException("No video stream captured.")
            if (!capturedAud.isNullOrBlank()) {
                val vidPart = File(workDir, "v_part.mp4")
                val audPart = File(workDir, "a_part.m4a")
                val merged = File(workDir, "$safeTitle.mp4")
                downloadStreamToFile(vidUrl, CHROME_UA, vidPart) { p ->
                    onProgress(0.08f + p * 0.57f, "${(8 + p * 57).toInt()}%")
                }
                downloadStreamToFile(capturedAud, CHROME_UA, audPart) { p ->
                    onProgress(0.65f + p * 0.25f, "${(65 + p * 25).toInt()}%")
                }
                onProgress(0.92f, "Merging MP4...")
                val muxedOk = runCatching { muxVideoAndAudio(vidPart, audPart, merged) }.getOrDefault(false)
                if (muxedOk && merged.exists() && merged.length() > 10_000L) {
                    onProgress(1f, "100%")
                    return merged
                }
            }
            val outFile = File(workDir, "$safeTitle.mp4")
            downloadStreamToFile(vidUrl, CHROME_UA, outFile) { p ->
                onProgress(0.10f + p * 0.88f, "${(10 + p * 88).toInt()}%")
            }
            return outFile
        }



        val targetHeight = when (quality) {
            QualityOption.VIDEO_360 -> 360
            QualityOption.VIDEO_480 -> 480
            QualityOption.VIDEO_720 -> 720
            QualityOption.VIDEO_1080 -> 1080
            else -> 2160
        }

        // 1. Check if a progressive MP4 matches closely
        val exactProgressive = bundle.progressiveMp4.firstOrNull { it.height == targetHeight }
            ?: if (targetHeight <= 360) bundle.progressiveMp4.lastOrNull() else null

        if (exactProgressive != null) {
            val outFile = File(workDir, "$safeTitle.mp4")
            downloadStreamToFile(exactProgressive.url, exactProgressive.userAgent, outFile) { p ->
                onProgress(0.08f + p * 0.90f, "${(8 + p * 90).toInt()}%")
            }
            return outFile
        }

        // 2. Adaptive Video (H.264 MP4) + Audio (M4A) muxed cleanly with Android MediaMuxer
        val videoFmt = bundle.adaptiveVideoMp4
            .filter { it.height in 1..targetHeight }
            .maxByOrNull { it.height }
            ?: bundle.adaptiveVideoMp4.minByOrNull { it.height }
        val audioFmt = bundle.adaptiveAudioM4a.firstOrNull()

        if (videoFmt != null && audioFmt != null) {
            val vidPart = File(workDir, "v_part.mp4")
            val audPart = File(workDir, "a_part.m4a")
            val merged = File(workDir, "$safeTitle.mp4")

            downloadStreamToFile(videoFmt.url, videoFmt.userAgent, vidPart) { p ->
                onProgress(0.05f + p * 0.60f, "${(5 + p * 60).toInt()}%")
            }
            downloadStreamToFile(audioFmt.url, audioFmt.userAgent, audPart) { p ->
                onProgress(0.65f + p * 0.25f, "${(65 + p * 25).toInt()}%")
            }
            onProgress(0.92f, "Merging HD MP4...")
            val muxedOk = runCatching { muxVideoAndAudio(vidPart, audPart, merged) }.getOrDefault(false)
            if (muxedOk && merged.exists() && merged.length() > 10_000L) {
                onProgress(1f, "100%")
                return merged
            }
        }

        // 3. Fallback to any progressive MP4
        val fallbackProg = bundle.progressiveMp4.firstOrNull()
            ?: throw IllegalStateException("No compatible MP4 stream available.")
        val outFile = File(workDir, "$safeTitle.mp4")
        downloadStreamToFile(fallbackProg.url, fallbackProg.userAgent, outFile) { p ->
            onProgress(0.08f + p * 0.90f, "${(8 + p * 90).toInt()}%")
        }
        return outFile
    }

    private fun downloadGenericSocialNative(
        url: String,
        workDir: File,
        onProgress: (Float, String) -> Unit
    ): File {
        onProgress(0.08f, "Extracting video...")
        val html = fetchHtml(url)
        val title = sanitizeFileName(
            extractMeta(html, "og:title") ?: extractTitleTag(html) ?: "${detectPlatform(url)}_video"
        ).ifBlank { "social_video_${System.currentTimeMillis()}" }

        val mp4Url = extractDirectVideoUrl(html)
            ?: if (url.lowercase().contains(".mp4")) url else null
            ?: throw IllegalStateException("Could not find direct video stream. Try playing it in the in-app browser first.")

        val outFile = File(workDir, "$title.mp4")
        downloadStreamToFile(mp4Url, CHROME_UA, outFile) { p ->
            onProgress(0.10f + p * 0.88f, "${(10 + p * 88).toInt()}%")
        }
        return outFile
    }

    private fun fetchHtml(url: String): String {
        return runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000
                readTimeout = 12000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", CHROME_UA)
                setRequestProperty("Accept-Language", "en-US,en;q=0.9")
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else ""
        }.getOrDefault("")
    }

    private fun extractMeta(html: String, property: String): String? {
        val p1 = Regex("""<meta[^>]+property=["']$property["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val p2 = Regex("""<meta[^>]+content=["']([^"']+)["'][^>]+property=["']$property["']""", RegexOption.IGNORE_CASE)
        return (p1.find(html)?.groupValues?.getOrNull(1) ?: p2.find(html)?.groupValues?.getOrNull(1))
            ?.replace("&amp;", "&")
            ?.trim()
            ?.takeIf { it.isNotBlank() }
    }

    private fun extractTitleTag(html: String): String? {
        return Regex("""<title[^>]*>([^<]+)</title>""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun extractDirectVideoUrl(html: String): String? {
        extractMeta(html, "og:video:secure_url")?.let { if (it.startsWith("http")) return it }
        extractMeta(html, "og:video")?.let { if (it.startsWith("http")) return it }

        val jsonPatterns = listOf(
            Regex(""""playable_url_quality_hd"\s*:\s*"([^"]+)""""),
            Regex(""""playable_url"\s*:\s*"([^"]+)""""),
            Regex(""""video_url"\s*:\s*"([^"]+)""""),
            Regex(""""playAddr"\s*:\s*"([^"]+)"""")
        )
        for (regex in jsonPatterns) {
            val raw = regex.find(html)?.groupValues?.getOrNull(1) ?: continue
            val clean = raw.replace("\\/", "/").replace("\\u0026", "&").replace("\\u0025", "%")
            if (clean.startsWith("http")) return clean
        }

        val mp4Regex = Regex("""https?://[^\s"'<>\\]+\.mp4[^\s"'<>\\]*""")
        return mp4Regex.find(html)?.value?.replace("&amp;", "&")
    }

    private fun downloadStreamToFile(
        streamUrl: String,
        userAgent: String,
        dest: File,
        onFraction: (Float) -> Unit
    ) {
        val conn = (URL(streamUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 25000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", userAgent)
        }
        if (conn.responseCode !in 200..299) {
            throw IllegalStateException("HTTP ${conn.responseCode} while downloading stream.")
        }
        val total = conn.contentLengthLong.coerceAtLeast(1L)
        conn.inputStream.use { input ->
            dest.outputStream().use { output ->
                val buf = ByteArray(32 * 1024)
                var downloaded = 0L
                while (true) {
                    val read = input.read(buf)
                    if (read == -1) break
                    output.write(buf, 0, read)
                    downloaded += read
                    if (total > 1L) {
                        onFraction((downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                    }
                }
            }
        }
    }

    private fun muxVideoAndAudio(videoFile: File, audioFile: File, outputFile: File): Boolean {
        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            videoExtractor.setDataSource(videoFile.absolutePath)
            audioExtractor.setDataSource(audioFile.absolutePath)

            var videoTrackIndex = -1
            var videoFormat: MediaFormat? = null
            for (i in 0 until videoExtractor.trackCount) {
                val fmt = videoExtractor.getTrackFormat(i)
                if (fmt.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true) {
                    videoTrackIndex = i
                    videoFormat = fmt
                    break
                }
            }

            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until audioExtractor.trackCount) {
                val fmt = audioExtractor.getTrackFormat(i)
                if (fmt.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    audioTrackIndex = i
                    audioFormat = fmt
                    break
                }
            }

            if (videoTrackIndex < 0 || audioTrackIndex < 0 || videoFormat == null || audioFormat == null) {
                return false
            }

            videoExtractor.selectTrack(videoTrackIndex)
            audioExtractor.selectTrack(audioTrackIndex)

            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val outVideoTrack = muxer.addTrack(videoFormat)
            val outAudioTrack = muxer.addTrack(audioFormat)
            muxer.start()

            val buffer = ByteBuffer.allocate(1024 * 1024)
            val info = MediaCodec.BufferInfo()

            while (true) {
                val sampleSize = videoExtractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break
                info.offset = 0
                info.size = sampleSize
                info.presentationTimeUs = videoExtractor.sampleTime
                info.flags = if ((videoExtractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                    MediaCodec.BUFFER_FLAG_KEY_FRAME
                } else 0
                muxer.writeSampleData(outVideoTrack, buffer, info)
                videoExtractor.advance()
            }

            while (true) {
                val sampleSize = audioExtractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break
                info.offset = 0
                info.size = sampleSize
                info.presentationTimeUs = audioExtractor.sampleTime
                info.flags = if ((audioExtractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                    MediaCodec.BUFFER_FLAG_KEY_FRAME
                } else 0
                muxer.writeSampleData(outAudioTrack, buffer, info)
                audioExtractor.advance()
            }

            return true
        } finally {
            runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { videoExtractor.release() }
            runCatching { audioExtractor.release() }
        }
    }

    private fun sanitizeFileName(name: String): String {
        return name.replace(Regex("""[\\/:*?"<>|]"""), "_").trim().take(75)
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
