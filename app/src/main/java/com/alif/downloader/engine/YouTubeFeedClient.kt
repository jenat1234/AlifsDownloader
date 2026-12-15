package com.alif.downloader.engine

import android.webkit.CookieManager
import com.alif.downloader.data.YouTubeFeedVideo
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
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

    suspend fun resolvePlayableStreamUrl(watchUrl: String): String? = withContext(Dispatchers.IO) {
        streamCache[watchUrl]?.let { return@withContext it }
        val resolved = runCatching {
            val req = YoutubeDLRequest(watchUrl).apply {
                addOption("--no-playlist")
                addOption("-f", "18/best[height<=480][ext=mp4]/best[ext=mp4]/best")
                addOption("--extractor-args", "youtube:player_client=android_vr,android")
            }
            val info = YoutubeDL.getInstance().getInfo(req)
            info.url
        }.getOrNull()
        if (!resolved.isNullOrBlank()) {
            streamCache[watchUrl] = resolved
        }
        resolved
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
}
