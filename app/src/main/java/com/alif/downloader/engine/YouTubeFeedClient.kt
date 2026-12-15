package com.alif.downloader.engine

import android.webkit.CookieManager
import com.alif.downloader.data.YouTubeCommentItem
import com.alif.downloader.data.YouTubeFeedVideo
import com.alif.downloader.data.YouTubeWatchDetails
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

object YouTubeFeedClient {

    private const val SEARCH_URL = "https://www.youtube.com/youtubei/v1/search?prettyPrint=false"
    private const val BROWSE_URL = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false"
    private const val NEXT_URL = "https://www.youtube.com/youtubei/v1/next?prettyPrint=false"
    private const val LIKE_URL = "https://www.youtube.com/youtubei/v1/like/like?prettyPrint=false"
    private const val REMOVE_LIKE_URL = "https://www.youtube.com/youtubei/v1/like/removelike?prettyPrint=false"
    private const val DISLIKE_URL = "https://www.youtube.com/youtubei/v1/like/dislike?prettyPrint=false"
    private const val SUBSCRIBE_URL = "https://www.youtube.com/youtubei/v1/subscription/subscribe?prettyPrint=false"
    private const val UNSUBSCRIBE_URL = "https://www.youtube.com/youtubei/v1/subscription/unsubscribe?prettyPrint=false"
    private const val CREATE_COMMENT_URL = "https://www.youtube.com/youtubei/v1/comment/create_comment?prettyPrint=false" 
    private const val ORIGIN = "https://www.youtube.com"

    fun isSignedIn(): Boolean {
        val c1 = runCatching { CookieManager.getInstance().getCookie(ORIGIN).orEmpty() }.getOrDefault("")
        val c2 = runCatching { CookieManager.getInstance().getCookie("https://m.youtube.com").orEmpty() }.getOrDefault("")
        val all = "$c1; $c2"
        return all.contains("SAPISID=") || all.contains("__Secure-3PAPISID=") || all.contains("SID=")
    }

    fun signOut() {
        runCatching {
            val cm = CookieManager.getInstance()
            cm.removeAllCookies(null)
            cm.flush()
        }
    }

    private fun extractCookieValue(cookies: String, name: String): String? {
        return cookies.split(";")
            .map { it.trim() }
            .firstOrNull { it.startsWith("$name=") }
            ?.substringAfter("=")
            ?.takeIf { it.isNotBlank() }
    }

    private fun buildSapisidHash(sapisid: String): String {
        val ts = (System.currentTimeMillis() / 1000L).toString()
        val raw = "$ts $sapisid $ORIGIN"
        val digest = MessageDigest.getInstance("SHA-1").digest(raw.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        return "SAPISIDHASH ${ts}_$hex"
    }

    private fun buildContextBody(extra: Map<String, Any>): String {
        val client = JSONObject().apply {
            put("clientName", "WEB")
            put("clientVersion", "2.20241120.01.00")
            put("hl", "en")
            put("gl", "BD")
        }
        val context = JSONObject().apply { put("client", client) }
        val root = JSONObject().apply {
            put("context", context)
            extra.forEach { (k, v) -> put(k, v) }
        }
        return root.toString()
    }

    private fun postJson(endpoint: String, body: String): JSONObject? {
        return runCatching {
            val cookies = runCatching {
                CookieManager.getInstance().getCookie(ORIGIN).orEmpty()
            }.getOrDefault("")
            val sapisid = extractCookieValue(cookies, "SAPISID")
                ?: extractCookieValue(cookies, "__Secure-3PAPISID")

            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10000
                readTimeout = 12000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Origin", ORIGIN)
                setRequestProperty("Referer", "$ORIGIN/")
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                )
                if (cookies.isNotBlank()) {
                    setRequestProperty("Cookie", cookies)
                }
                if (sapisid != null) {
                    val auth = buildSapisidHash(sapisid)
                    setRequestProperty("Authorization", auth)
                    setRequestProperty("X-Origin", ORIGIN)
                }
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body) }
            val code = conn.responseCode
            if (code !in 200..299) return@runCatching null
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            JSONObject(text)
        }.getOrNull()
    }

    suspend fun fetchHomeFeed(query: String, usePersonalizedHome: Boolean = false): List<YouTubeFeedVideo> =
        withContext(Dispatchers.IO) {
            if (usePersonalizedHome && isSignedIn()) {
                val homeJson = postJson(BROWSE_URL, buildContextBody(mapOf("browseId" to "FEwhat_to_watch")))
                val homeVideos = if (homeJson != null) extractVideos(homeJson, shortsOnly = false) else emptyList()
                if (homeVideos.isNotEmpty()) return@withContext homeVideos
            }
            val json = postJson(SEARCH_URL, buildContextBody(mapOf("query" to query)))
            val parsed = if (json != null) extractVideos(json, shortsOnly = false) else emptyList()
            if (parsed.isNotEmpty()) return@withContext parsed
            val browseJson = postJson(BROWSE_URL, buildContextBody(mapOf("browseId" to "FEtrending")))
            if (browseJson != null) extractVideos(browseJson, shortsOnly = false) else emptyList()
        }

    
    suspend fun fetchSubscriptions(): List<YouTubeFeedVideo> = withContext(Dispatchers.IO) {
        if (!isSignedIn()) return@withContext emptyList()
        val json = postJson(BROWSE_URL, buildContextBody(mapOf("browseId" to "FEsubscriptions")))
        if (json != null) extractVideos(json, shortsOnly = false) else emptyList()
    }

    suspend fun fetchYouTubeHistory(): List<YouTubeFeedVideo> = withContext(Dispatchers.IO) {
        if (!isSignedIn()) return@withContext emptyList()
        val json = postJson(BROWSE_URL, buildContextBody(mapOf("browseId" to "FEhistory")))
        if (json != null) extractVideos(json, shortsOnly = false) else emptyList()
    }

    suspend fun searchVideos(query: String): List<YouTubeFeedVideo> = withContext(Dispatchers.IO) {
        val json = postJson(SEARCH_URL, buildContextBody(mapOf("query" to query)))
        if (json != null) extractVideos(json, shortsOnly = false) else emptyList()
    }

    suspend fun fetchShorts(query: String = "#shorts bangla funny music"): List<YouTubeFeedVideo> = withContext(Dispatchers.IO) {
        val json = postJson(SEARCH_URL, buildContextBody(mapOf("query" to query)))
        val parsed = if (json != null) extractVideos(json, shortsOnly = true) else emptyList()
        if (parsed.isNotEmpty()) return@withContext parsed
        val fallback = if (json != null) extractVideos(json, shortsOnly = false) else emptyList()
        fallback.map { it.copy(isShort = true) }
    }

    private val streamCache = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val capturedVideoStreams = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val capturedAudioStreams = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun capturePlayableUrl(videoId: String?, rawUrl: String?) {
        if (videoId.isNullOrBlank() || rawUrl.isNullOrBlank()) return
        if (!rawUrl.contains("googlevideo.com/videoplayback", ignoreCase = true)) return
        if (rawUrl.contains("&oad=") || rawUrl.contains("adformat=")) return

        // Strip range/rn/rbuf so the URL downloads the full file cleanly
        val cleanUrl = rawUrl
            .replace(Regex("[&?]range=[^&]*"), "")
            .replace(Regex("[&?]rn=[^&]*"), "")
            .replace(Regex("[&?]rbuf=[^&]*"), "")
            .replace("?&", "?")

        val lower = cleanUrl.lowercase()
        if (lower.contains("mime=video%2fmp4") || lower.contains("mime=video/mp4")) {
            capturedVideoStreams[videoId] = cleanUrl
        } else if (lower.contains("mime=audio%2fmp4") || lower.contains("mime=audio/mp4")) {
            capturedAudioStreams[videoId] = cleanUrl
        } else if (lower.contains("mime=audio")) {
            capturedAudioStreams.putIfAbsent(videoId, cleanUrl)
        }
    }

    fun getCapturedStreams(videoId: String): Pair<String?, String?> {
        return Pair(capturedVideoStreams[videoId], capturedAudioStreams[videoId])
    }

    private const val PLAYER_URL = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false"

    data class StreamFormat(
        val itag: Int,
        val url: String,
        val mimeType: String,
        val height: Int,
        val bitrate: Int,
        val userAgent: String
    )

    data class PlayerBundle(
        val videoId: String,
        val title: String,
        val author: String,
        val durationSec: Int,
        val thumbnailUrl: String,
        val progressiveMp4: List<StreamFormat>,
        val adaptiveVideoMp4: List<StreamFormat>,
        val adaptiveAudioM4a: List<StreamFormat>,
        val hlsManifestUrl: String?
    )

    fun invalidateStreamCache(watchUrl: String) {
        streamCache.remove(watchUrl)
    }

    fun extractVideoIdFromUrl(url: String): String? {
        val patterns = listOf(
            Regex("[?&]v=([A-Za-z0-9_-]{11})"),
            Regex("youtu\\.be/([A-Za-z0-9_-]{11})"),
            Regex("/shorts/([A-Za-z0-9_-]{11})"),
            Regex("/embed/([A-Za-z0-9_-]{11})")
        )
        for (regex in patterns) {
            regex.find(url)?.groupValues?.getOrNull(1)?.let { return it }
        }
        return null
    }

    suspend fun fetchPlayerBundle(videoId: String): PlayerBundle? = withContext(Dispatchers.IO) {
        val clients = listOf(
            Triple(
                "ANDROID_VR",
                "1.60.19",
                "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 14; en_US; Quest 3; Build/SQ3A.220605.009.A1) gzip"
            ),
            Triple(
                "IOS",
                "19.45.4",
                "com.google.ios.youtube/19.45.4 (iPhone16,2; U; CPU iOS 18_1_0 like Mac OS X; en_US)"
            ),
            Triple(
                "ANDROID",
                "19.45.38",
                "com.google.android.youtube/19.45.38 (Linux; U; Android 14; en_US) gzip"
            ),
            Triple(
                "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
                "2.0",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
            )
        )
        for ((clientName, clientVersion, ua) in clients) {
            val bundle = runCatching {
                val clientObj = JSONObject().apply {
                    put("clientName", clientName)
                    put("clientVersion", clientVersion)
                    put("hl", "en")
                    put("gl", "BD")
                    if (clientName == "IOS") {
                        put("deviceMake", "Apple")
                        put("deviceModel", "iPhone16,2")
                        put("osName", "iPhone")
                        put("osVersion", "18.1.0.22B83")
                    } else if (clientName == "ANDROID") {
                        put("androidSdkVersion", 34)
                    }
                }
                val ctxObj = JSONObject().put("client", clientObj)
                if (clientName == "TVHTML5_SIMPLY_EMBEDDED_PLAYER") {
                    ctxObj.put("thirdParty", JSONObject().put("embedUrl", "https://www.youtube.com/"))
                }
                val body = JSONObject().apply {
                    put("context", ctxObj)
                    put("videoId", videoId)
                    put("contentCheckOk", true)
                    put("racyCheckOk", true)
                }.toString()

                val conn = (URL(PLAYER_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 9000
                    readTimeout = 12000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("User-Agent", ua)
                    setRequestProperty("Origin", ORIGIN)
                    val cookies = runCatching { CookieManager.getInstance().getCookie(ORIGIN).orEmpty() }.getOrDefault("")
                    if (cookies.isNotBlank()) setRequestProperty("Cookie", cookies)
                    val sapisid = extractCookieValue(cookies, "SAPISID")
                        ?: extractCookieValue(cookies, "__Secure-3PAPISID")
                    if (sapisid != null) {
                        setRequestProperty("Authorization", buildSapisidHash(sapisid))
                        setRequestProperty("X-Origin", ORIGIN)
                    }
                }
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body) }
                if (conn.responseCode !in 200..299) return@runCatching null
                val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                val streamingData = json.optJSONObject("streamingData") ?: return@runCatching null
                val videoDetails = json.optJSONObject("videoDetails")

                val prog = mutableListOf<StreamFormat>()
                val formats = streamingData.optJSONArray("formats")
                if (formats != null) {
                    for (i in 0 until formats.length()) {
                        val f = formats.optJSONObject(i) ?: continue
                        val fUrl = f.optString("url").takeIf { it.isNotBlank() } ?: continue
                        val mime = f.optString("mimeType")
                        if (mime.contains("video/mp4", true)) {
                            prog.add(
                                StreamFormat(
                                    itag = f.optInt("itag", 0),
                                    url = fUrl,
                                    mimeType = mime,
                                    height = f.optInt("height", 360),
                                    bitrate = f.optInt("bitrate", 0),
                                    userAgent = ua
                                )
                            )
                        }
                    }
                }

                val adapVid = mutableListOf<StreamFormat>()
                val adapAud = mutableListOf<StreamFormat>()
                val adaptive = streamingData.optJSONArray("adaptiveFormats")
                if (adaptive != null) {
                    for (i in 0 until adaptive.length()) {
                        val f = adaptive.optJSONObject(i) ?: continue
                        val fUrl = f.optString("url").takeIf { it.isNotBlank() } ?: continue
                        val mime = f.optString("mimeType")
                        if (mime.contains("video/mp4", true) && mime.contains("avc1", true)) {
                            adapVid.add(
                                StreamFormat(
                                    itag = f.optInt("itag", 0),
                                    url = fUrl,
                                    mimeType = mime,
                                    height = f.optInt("height", 0),
                                    bitrate = f.optInt("bitrate", 0),
                                    userAgent = ua
                                )
                            )
                        } else if (mime.contains("audio/mp4", true)) {
                            adapAud.add(
                                StreamFormat(
                                    itag = f.optInt("itag", 0),
                                    url = fUrl,
                                    mimeType = mime,
                                    height = 0,
                                    bitrate = f.optInt("bitrate", 0),
                                    userAgent = ua
                                )
                            )
                        }
                    }
                }

                val hls = streamingData.optString("hlsManifestUrl").takeIf { it.isNotBlank() }
                if (prog.isEmpty() && adapVid.isEmpty() && adapAud.isEmpty() && hls == null) {
                    return@runCatching null
                }

                PlayerBundle(
                    videoId = videoId,
                    title = videoDetails?.optString("title").orEmpty().ifBlank { "YouTube Video" },
                    author = videoDetails?.optString("author").orEmpty().ifBlank { "YouTube" },
                    durationSec = videoDetails?.optString("lengthSeconds")?.toIntOrNull() ?: 0,
                    thumbnailUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
                    progressiveMp4 = prog.sortedByDescending { it.height },
                    adaptiveVideoMp4 = adapVid.sortedByDescending { it.height },
                    adaptiveAudioM4a = adapAud.sortedByDescending { it.bitrate },
                    hlsManifestUrl = hls
                )
            }.getOrNull()
            if (bundle != null) return@withContext bundle
        }
        null
    }

    suspend fun resolvePlayableStreamUrl(watchUrl: String): String? = withContext(Dispatchers.IO) {
        streamCache[watchUrl]?.let { return@withContext it }
        val videoId = extractVideoIdFromUrl(watchUrl) ?: return@withContext null
        val bundle = fetchPlayerBundle(videoId) ?: return@withContext null
        val best = bundle.progressiveMp4.firstOrNull()?.url ?: bundle.hlsManifestUrl
        if (!best.isNullOrBlank()) {
            streamCache[watchUrl] = best
        }
        best
    }

    private fun extractVideos(root: JSONObject, shortsOnly: Boolean): List<YouTubeFeedVideo> {
        val out = mutableListOf<YouTubeFeedVideo>()
        val seen = HashSet<String>()
        walkJson(root, out, seen, shortsOnly)
        return out
    }

    private fun walkJson(
        node: Any?,
        out: MutableList<YouTubeFeedVideo>,
        seen: MutableSet<String>,
        shortsOnly: Boolean
    ) {
        if (out.size >= 30) return
        when (node) {
            is JSONObject -> {
                if (node.has("adSlotRenderer") || node.has("promotedSparklesWebRenderer") || node.has("promotedVideoRenderer")) {
                    return
                }
                if (node.has("compactVideoRenderer")) {
                    val cvr = node.optJSONObject("compactVideoRenderer")
                    if (cvr != null) {
                        parseVideoRenderer(cvr)?.let { v ->
                            if (!shortsOnly && seen.add(v.videoId)) out.add(v)
                        }
                    }
                }
                if (node.has("videoRenderer")) {
                    val vr = node.optJSONObject("videoRenderer")
                    if (vr != null) {
                        parseVideoRenderer(vr)?.let { v ->
                            if (!shortsOnly && seen.add(v.videoId)) out.add(v)
                        }
                    }
                }
                if (node.has("reelItemRenderer")) {
                    val rr = node.optJSONObject("reelItemRenderer")
                    if (rr != null) {
                        parseReelRenderer(rr)?.let { v ->
                            if (seen.add(v.videoId)) out.add(v)
                        }
                    }
                }
                if (node.has("shortsLockupViewModel")) {
                    val sl = node.optJSONObject("shortsLockupViewModel")
                    if (sl != null) {
                        parseShortsLockup(sl)?.let { v ->
                            if (seen.add(v.videoId)) out.add(v)
                        }
                    }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    walkJson(node.opt(k), out, seen, shortsOnly)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    walkJson(node.opt(i), out, seen, shortsOnly)
                }
            }
        }
    }

    private fun parseVideoRenderer(vr: JSONObject): YouTubeFeedVideo? {
        val id = vr.optString("videoId").takeIf { it.isNotBlank() } ?: return null
        val title = readText(vr.optJSONObject("title")).ifBlank { return null }
        val channel = readText(vr.optJSONObject("ownerText"))
            .ifBlank { readText(vr.optJSONObject("shortBylineText")) }
            .ifBlank { "YouTube" }
        val duration = readText(vr.optJSONObject("lengthText")).ifBlank { "Video" }
        val views = readText(vr.optJSONObject("shortViewCountText"))
            .ifBlank { readText(vr.optJSONObject("viewCountText")) }
        val thumb = extractThumb(vr.optJSONObject("thumbnail"))
            ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg"
        return YouTubeFeedVideo(
            videoId = id,
            title = title,
            channel = channel,
            duration = duration,
            views = views,
            thumbnailUrl = thumb,
            isShort = duration.equals("SHORTS", true)
        )
    }

    private fun parseReelRenderer(rr: JSONObject): YouTubeFeedVideo? {
        val id = rr.optString("videoId").takeIf { it.isNotBlank() } ?: return null
        val title = readText(rr.optJSONObject("headline")).ifBlank { "YouTube Short" }
        val views = readText(rr.optJSONObject("viewCountText"))
        val thumb = extractThumb(rr.optJSONObject("thumbnail"))
            ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg"
        return YouTubeFeedVideo(
            videoId = id,
            title = title,
            channel = "Shorts",
            duration = "Shorts",
            views = views,
            thumbnailUrl = thumb,
            isShort = true
        )
    }

    private fun parseShortsLockup(sl: JSONObject): YouTubeFeedVideo? {
        val entityId = sl.optString("entityId")
        val onTap = sl.optJSONObject("onTap")?.optJSONObject("innertubeCommand")
            ?.optJSONObject("reelWatchEndpoint")?.optString("videoId")
        val id = onTap?.takeIf { it.isNotBlank() }
            ?: entityId.removePrefix("shorts-shelf-item-").takeIf { it.length in 8..16 }
            ?: return null
        val title = sl.optJSONObject("overlayMetadata")
            ?.optJSONObject("primaryText")
            ?.optString("content")
            ?.takeIf { it.isNotBlank() } ?: "YouTube Short"
        val views = sl.optJSONObject("overlayMetadata")
            ?.optJSONObject("secondaryText")
            ?.optString("content") ?: ""
        val thumb = sl.optJSONObject("thumbnail")
            ?.optJSONArray("sources")
            ?.let { arr -> if (arr.length() > 0) arr.optJSONObject(arr.length() - 1)?.optString("url") else null }
            ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg"
        return YouTubeFeedVideo(
            videoId = id,
            title = title,
            channel = "Shorts",
            duration = "Shorts",
            views = views,
            thumbnailUrl = thumb,
            isShort = true
        )
    }

    private fun readText(obj: JSONObject?): String {
        if (obj == null) return ""
        obj.optString("simpleText").takeIf { it.isNotBlank() }?.let { return it }
        val runs = obj.optJSONArray("runs") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until runs.length()) {
            sb.append(runs.optJSONObject(i)?.optString("text").orEmpty())
        }
        return sb.toString().trim()
    }

    private fun extractThumb(thumbObj: JSONObject?): String? {
        val arr = thumbObj?.optJSONArray("thumbnails") ?: return null
        if (arr.length() == 0) return null
        return arr.optJSONObject(arr.length() - 1)?.optString("url")?.takeIf { it.isNotBlank() }
    }

    suspend fun fetchWatchDetails(videoId: String): YouTubeWatchDetails? = withContext(Dispatchers.IO) {
        val root = postJson(NEXT_URL, buildContextBody(mapOf("videoId" to videoId))) ?: return@withContext null

        var title = ""
        var viewsText = ""
        var publishedTimeText = ""
        var likesText = ""
        var isLiked = false
        var isDisliked = false
        var channelName = ""
        var channelHandle = ""
        var channelId = ""
        var channelAvatarUrl = ""
        var subscriberCountText = ""
        var isSubscribed = false
        var description = ""
        var commentCountText = ""
        var commentsContinuation: String? = null
        var createCommentParams: String? = null

        fun findFirstObject(node: Any?, key: String): JSONObject? {
            when (node) {
                is JSONObject -> {
                    if (node.has(key)) return node.optJSONObject(key)
                    val keys = node.keys()
                    while (keys.hasNext()) {
                        findFirstObject(node.opt(keys.next()), key)?.let { return it }
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) {
                        findFirstObject(node.opt(i), key)?.let { return it }
                    }
                }
            }
            return null
        }

        fun findCommentsContinuation(node: Any?): String? {
            when (node) {
                is JSONObject -> {
                    val cont = node.optJSONObject("continuationEndpoint")
                        ?.optJSONObject("continuationCommand")
                        ?.optString("token")
                    if (!cont.isNullOrBlank()) return cont
                    val keys = node.keys()
                    while (keys.hasNext()) {
                        findCommentsContinuation(node.opt(keys.next()))?.let { return it }
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) {
                        findCommentsContinuation(node.opt(i))?.let { return it }
                    }
                }
            }
            return null
        }

        findFirstObject(root, "videoPrimaryInfoRenderer")?.let { p ->
            title = readText(p.optJSONObject("title"))
            val vc = p.optJSONObject("viewCount")?.optJSONObject("videoViewCountRenderer")
            viewsText = readText(vc?.optJSONObject("shortViewCount"))
                .ifBlank { readText(vc?.optJSONObject("viewCount")) }
            publishedTimeText = readText(p.optJSONObject("relativeDateText"))
                .ifBlank { readText(p.optJSONObject("dateText")) }

            // Like / Dislike status & count
            val seg = findFirstObject(p, "segmentedLikeDislikeButtonViewModel")
            if (seg != null) {
                val likeBtn = findFirstObject(seg.optJSONObject("likeButtonViewModel"), "toggleButtonViewModel")
                val btnVm = likeBtn?.optJSONObject("defaultButtonViewModel")?.optJSONObject("buttonViewModel")
                likesText = btnVm?.optString("title").orEmpty()
                isLiked = likeBtn?.optBoolean("isToggled", false) == true
                val dislikeBtn = findFirstObject(seg.optJSONObject("dislikeButtonViewModel"), "toggleButtonViewModel")
                isDisliked = dislikeBtn?.optBoolean("isToggled", false) == true
            } else {
                val likeToggle = findFirstObject(p, "toggleButtonRenderer")
                if (likeToggle != null) {
                    isLiked = likeToggle.optBoolean("isToggled", false)
                    likesText = readText(likeToggle.optJSONObject("defaultText"))
                }
            }
        }

        findFirstObject(root, "videoSecondaryInfoRenderer")?.let { s ->
            val owner = s.optJSONObject("owner")?.optJSONObject("videoOwnerRenderer")
            if (owner != null) {
                channelName = readText(owner.optJSONObject("title"))
                channelId = owner.optJSONObject("navigationEndpoint")
                    ?.optJSONObject("browseEndpoint")
                    ?.optString("browseId").orEmpty()
                channelHandle = owner.optJSONObject("navigationEndpoint")
                    ?.optJSONObject("browseEndpoint")
                    ?.optString("canonicalBaseUrl")
                    ?.removePrefix("/")
                    ?.takeIf { it.startsWith("@") }.orEmpty()
                channelAvatarUrl = extractThumb(owner.optJSONObject("thumbnail")).orEmpty()
                subscriberCountText = readText(owner.optJSONObject("subscriberCountText"))
            }
            val subBtn = s.optJSONObject("subscribeButton")?.optJSONObject("subscribeButtonRenderer")
            if (subBtn != null) {
                isSubscribed = subBtn.optBoolean("subscribed", false)
                if (channelId.isBlank()) channelId = subBtn.optString("channelId")
            }
            description = s.optJSONObject("attributedDescription")?.optString("content")
                ?.takeIf { it.isNotBlank() }
                ?: readText(s.optJSONObject("description"))
        }

        findFirstObject(root, "commentsEntryPointHeaderRenderer")?.let { ch ->
            commentCountText = readText(ch.optJSONObject("commentCount"))
        }

        // Find comments section continuation
        val panels = root.optJSONArray("engagementPanels")
        if (panels != null) {
            for (i in 0 until panels.length()) {
                val panel = panels.optJSONObject(i)?.optJSONObject("engagementPanelSectionListRenderer") ?: continue
                if (panel.optString("panelIdentifier").contains("comment", ignoreCase = true)) {
                    commentsContinuation = findCommentsContinuation(panel)
                    if (commentsContinuation != null) break
                }
            }
        }
        if (commentsContinuation == null) {
            commentsContinuation = findCommentsContinuation(findFirstObject(root, "itemSectionRenderer"))
        }

        val related = mutableListOf<YouTubeFeedVideo>()
        val seen = HashSet<String>().apply { add(videoId) }
        val secondary = root.optJSONObject("contents")
            ?.optJSONObject("twoColumnWatchNextResults")
            ?.optJSONObject("secondaryResults")
        walkJson(secondary ?: root, related, seen, shortsOnly = false)

        YouTubeWatchDetails(
            videoId = videoId,
            title = title,
            channelName = channelName.ifBlank { "YouTube" },
            channelHandle = channelHandle,
            channelId = channelId,
            channelAvatarUrl = channelAvatarUrl,
            subscriberCountText = subscriberCountText,
            isSubscribed = isSubscribed,
            viewsText = viewsText,
            publishedTimeText = publishedTimeText,
            likesText = likesText,
            isLiked = isLiked,
            isDisliked = isDisliked,
            description = description,
            commentCountText = commentCountText,
            commentsContinuation = commentsContinuation,
            createCommentParams = createCommentParams,
            relatedVideos = related.take(15)
        )
    }

    data class CommentsPage(
        val comments: List<YouTubeCommentItem>,
        val nextContinuation: String?,
        val createCommentParams: String?,
        val topSortContinuation: String?,
        val newestSortContinuation: String?
    )

    suspend fun fetchComments(continuationToken: String): CommentsPage = withContext(Dispatchers.IO) {
        val root = postJson(NEXT_URL, buildContextBody(mapOf("continuation" to continuationToken)))
            ?: return@withContext CommentsPage(emptyList(), null, null, null, null)

        val comments = mutableListOf<YouTubeCommentItem>()
        val seenIds = HashSet<String>()
        var nextCont: String? = null
        var createParams: String? = null
        var topCont: String? = null
        var newestCont: String? = null

        fun walkComments(node: Any?) {
            when (node) {
                is JSONObject -> {
                    if (node.has("commentEntityPayload")) {
                        val ce = node.optJSONObject("commentEntityPayload")
                        val props = ce?.optJSONObject("properties")
                        val author = ce?.optJSONObject("author")
                        val toolbar = ce?.optJSONObject("toolbar")
                        val cid = props?.optString("commentId").orEmpty()
                        val text = props?.optJSONObject("content")?.optString("content").orEmpty()
                        if (cid.isNotBlank() && text.isNotBlank() && seenIds.add(cid)) {
                            comments.add(
                                YouTubeCommentItem(
                                    id = cid,
                                    author = author?.optString("displayName").orEmpty().ifBlank { "YouTube User" },
                                    avatarUrl = author?.optString("avatarThumbnailUrl").orEmpty(),
                                    publishedTime = props?.optString("publishedTime").orEmpty(),
                                    text = text,
                                    likesCount = toolbar?.optString("likeCountNotliked").orEmpty(),
                                    replyCount = toolbar?.optString("replyCount").orEmpty()
                                )
                            )
                        }
                    }
                    if (node.has("commentRenderer")) {
                        val cr = node.optJSONObject("commentRenderer")
                        val cid = cr?.optString("commentId").orEmpty()
                        val text = readText(cr?.optJSONObject("contentText"))
                        if (cid.isNotBlank() && text.isNotBlank() && seenIds.add(cid)) {
                            comments.add(
                                YouTubeCommentItem(
                                    id = cid,
                                    author = readText(cr?.optJSONObject("authorText")).ifBlank { "YouTube User" },
                                    avatarUrl = extractThumb(cr?.optJSONObject("authorThumbnail")).orEmpty(),
                                    publishedTime = readText(cr?.optJSONObject("publishedTimeText")),
                                    text = text,
                                    likesCount = readText(cr?.optJSONObject("voteCount")),
                                    replyCount = cr?.optString("replyCount").orEmpty()
                                )
                            )
                        }
                    }
                    if (createParams == null && node.has("createCommentEndpoint")) {
                        createParams = node.optJSONObject("createCommentEndpoint")?.optString("createCommentParams")
                            ?.takeIf { it.isNotBlank() }
                    }
                    if (node.has("subMenuItems")) {
                        val items = node.optJSONArray("subMenuItems")
                        if (items != null) {
                            for (i in 0 until items.length()) {
                                val item = items.optJSONObject(i) ?: continue
                                val title = item.optString("title")
                                val token = item.optJSONObject("serviceEndpoint")
                                    ?.optJSONObject("continuationCommand")
                                    ?.optString("token")
                                if (!token.isNullOrBlank()) {
                                    if (title.contains("Top", true)) topCont = token
                                    if (title.contains("Newest", true)) newestCont = token
                                }
                            }
                        }
                    }
                    if (nextCont == null && node.has("continuationItemRenderer")) {
                        val token = node.optJSONObject("continuationItemRenderer")
                            ?.optJSONObject("continuationEndpoint")
                            ?.optJSONObject("continuationCommand")
                            ?.optString("token")
                        if (!token.isNullOrBlank() && token != continuationToken) {
                            nextCont = token
                        }
                    }
                    val keys = node.keys()
                    while (keys.hasNext()) {
                        walkComments(node.opt(keys.next()))
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) {
                        walkComments(node.opt(i))
                    }
                }
            }
        }

        walkComments(root)
        CommentsPage(comments, nextCont, createParams, topCont, newestCont)
    }

    suspend fun setLikeState(videoId: String, action: String): Boolean = withContext(Dispatchers.IO) {
        if (!isSignedIn()) return@withContext false
        val endpoint = when (action) {
            "like" -> LIKE_URL
            "dislike" -> DISLIKE_URL
            else -> REMOVE_LIKE_URL
        }
        val target = JSONObject().put("videoId", videoId)
        postJson(endpoint, buildContextBody(mapOf("target" to target))) != null
    }

    suspend fun setSubscribeState(channelId: String, subscribe: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (!isSignedIn() || channelId.isBlank()) return@withContext false
        val endpoint = if (subscribe) SUBSCRIBE_URL else UNSUBSCRIBE_URL
        val ids = JSONArray().put(channelId)
        postJson(endpoint, buildContextBody(mapOf("channelIds" to ids))) != null
    }

    suspend fun postComment(createCommentParams: String?, commentText: String): Boolean = withContext(Dispatchers.IO) {
        if (!isSignedIn() || createCommentParams.isNullOrBlank() || commentText.isBlank()) return@withContext false
        val res = postJson(
            CREATE_COMMENT_URL,
            buildContextBody(
                mapOf(
                    "createCommentParams" to createCommentParams,
                    "commentText" to commentText
                )
            )
        )
        res != null
    }
}
