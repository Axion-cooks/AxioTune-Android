package com.axiotune.app.data

import com.axiotune.app.model.StreamResult
import com.axiotune.app.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Direct-from-phone YouTube Music InnerTube client.
 * Uses the user's own IP (avoids datacenter bot-blocks) with multi-client audio fallback.
 */
class InnerTubeClient(private val store: AppStore) {
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private data class ClientProfile(
        val name: String,
        val version: String,
        val userAgent: String,
        val origin: String = "https://music.youtube.com",
        val apiHost: String = "https://music.youtube.com",
        val useAuth: Boolean = false,
        val extraClient: JSONObject.() -> Unit = {}
    )

    private val iosPlayer = ClientProfile(
        name = "IOS",
        version = "19.45.4",
        userAgent = "com.google.ios.youtube/19.45.4 (iPhone16,2; U; CPU iOS 18_1_0 like Mac OS X;)",
        origin = "https://www.youtube.com",
        apiHost = "https://www.youtube.com",
        useAuth = false,
        extraClient = {
            put("deviceMake", "Apple")
            put("deviceModel", "iPhone16,2")
            put("osName", "iPhone")
            put("osVersion", "18.1.0.22B83")
        }
    )

    private val androidMusicPlayer = ClientProfile(
        name = "ANDROID_MUSIC",
        version = "7.27.52",
        userAgent = "com.google.android.apps.youtube.music/7.27.52 (Linux; U; Android 14) gzip",
        origin = "https://music.youtube.com",
        apiHost = "https://music.youtube.com",
        useAuth = false,
        extraClient = {
            put("androidSdkVersion", 34)
        }
    )

    private val androidVrPlayer = ClientProfile(
        name = "ANDROID_VR",
        version = "1.60.19",
        userAgent = "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
        origin = "https://www.youtube.com",
        apiHost = "https://www.youtube.com",
        useAuth = false,
        extraClient = {
            put("deviceMake", "Oculus")
            put("deviceModel", "Quest 3")
            put("osName", "Android")
            put("osVersion", "12L")
            put("androidSdkVersion", 32)
        }
    )

    private val webRemix = ClientProfile(
        name = "WEB_REMIX",
        version = "1.20250115.01.00",
        userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
        origin = "https://music.youtube.com",
        apiHost = "https://music.youtube.com",
        useAuth = true
    )

    suspend fun searchSongs(query: String): List<Track> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val body = baseBody(webRemix)
            .put("query", query.trim())
            .put("params", "EgWKAQIIAWoKEAMQBBAJEAoQBQ%3D%3D") // songs filter
        val json = post("/youtubei/v1/search?prettyPrint=false", body, webRemix) ?: return@withContext emptyList()
        val results = parseTracksFromSearch(json)
        if (results.isNotEmpty()) return@withContext results
        // Unfiltered fallback
        val fallbackBody = baseBody(webRemix).put("query", query.trim())
        val fallbackJson = post("/youtubei/v1/search?prettyPrint=false", fallbackBody, webRemix) ?: return@withContext emptyList()
        parseTracksFromSearch(fallbackJson)
    }

    suspend fun fetchRadioQueue(videoId: String): List<Track> = withContext(Dispatchers.IO) {
        if (videoId.isBlank()) return@withContext emptyList()
        val body = baseBody(webRemix)
            .put("videoId", videoId)
            .put("playlistId", "RDAMVM$videoId")
            .put("isAudioOnly", true)
        val json = post("/youtubei/v1/next?prettyPrint=false", body, webRemix) ?: return@withContext emptyList()
        parseTracksFromNext(json, videoId)
    }

    suspend fun resolveStream(videoId: String): StreamResult? = withContext(Dispatchers.IO) {
        val profiles = listOf(androidVrPlayer, iosPlayer, androidMusicPlayer, webRemix)
        for (profile in profiles) {
            val body = baseBody(profile)
                .put("videoId", videoId)
                .put("contentCheckOk", true)
                .put("racyCheckOk", true)
            val json = post("/youtubei/v1/player?prettyPrint=false", body, profile) ?: continue
            val status = json.optJSONObject("playabilityStatus")?.optString("status")
            if (status != null && status != "OK") continue
            val adaptive = json.optJSONObject("streamingData")?.optJSONArray("adaptiveFormats") ?: continue
            val best = pickBestAudioFormat(adaptive) ?: continue
            val url = best.optString("url")
            if (url.isBlank()) continue
            val mimeRaw = best.optString("mimeType", "audio/mp4")
            val mime = mimeRaw.substringBefore(";").trim()
            val bitrate = best.optInt("averageBitrate", best.optInt("bitrate", 128000)) / 1000
            return@withContext StreamResult(
                url = url,
                userAgent = profile.userAgent,
                mimeType = mime,
                bitrateKbps = bitrate
            )
        }
        null
    }

    private fun pickBestAudioFormat(formats: JSONArray): JSONObject? {
        var bestM4a: JSONObject? = null
        var bestM4aBitrate = -1
        var bestAny: JSONObject? = null
        var bestAnyBitrate = -1
        for (i in 0 until formats.length()) {
            val f = formats.optJSONObject(i) ?: continue
            val mime = f.optString("mimeType")
            val url = f.optString("url")
            if (!mime.startsWith("audio/") || url.isBlank()) continue
            val br = f.optInt("averageBitrate", f.optInt("bitrate", 0))
            if (br > bestAnyBitrate) {
                bestAnyBitrate = br
                bestAny = f
            }
            if (mime.contains("mp4") && br > bestM4aBitrate) {
                bestM4aBitrate = br
                bestM4a = f
            }
        }
        // Prefer m4a (AAC) for widest Android hardware decoder + offline compatibility
        return bestM4a ?: bestAny
    }

    private fun baseBody(profile: ClientProfile): JSONObject {
        val client = JSONObject()
            .put("clientName", profile.name)
            .put("clientVersion", profile.version)
            .put("hl", "en")
            .put("gl", "IN")
        profile.extraClient(client)
        return JSONObject().put("context", JSONObject().put("client", client))
    }

    private fun post(path: String, body: JSONObject, profile: ClientProfile): JSONObject? {
        return runCatching {
            val builder = Request.Builder()
                .url(profile.apiHost + path)
                .header("User-Agent", profile.userAgent)
                .header("Origin", profile.origin)
                .header("Referer", "${profile.origin}/")
                .header("Content-Type", "application/json")
                .post(body.toString().toRequestBody(jsonType))

            if (profile.useAuth) {
                val cookie = store.getAuthCookie()
                if (cookie.isNotBlank()) {
                    builder.header("Cookie", cookie)
                    buildSapiSidHash(cookie, profile.origin)?.let {
                        builder.header("Authorization", it)
                    }
                }
            }
            http.newCall(builder.build()).execute().use { res ->
                if (!res.isSuccessful) return@runCatching null
                val raw = res.body?.string() ?: return@runCatching null
                JSONObject(raw)
            }
        }.getOrNull()
    }

    private fun buildSapiSidHash(cookie: String, origin: String): String? {
        val sapisid = cookie.split(";")
            .map { it.trim() }
            .firstOrNull { it.startsWith("SAPISID=") || it.startsWith("__Secure-3PAPISID=") }
            ?.substringAfter("=")
            ?: return null
        val ts = System.currentTimeMillis() / 1000L
        val hashInput = "$ts $sapisid $origin"
        val digest = MessageDigest.getInstance("SHA-1").digest(hashInput.toByteArray())
        val hex = digest.joinToString("") { "%02x".format(it) }
        return "SAPISIDHASH ${ts}_$hex"
    }

    private fun parseTracksFromSearch(json: JSONObject): List<Track> {
        val out = mutableListOf<Track>()
        val seen = mutableSetOf<String>()
        collectMusicResponsiveItems(json) { obj ->
            val vid = obj.optJSONObject("playlistItemData")?.optString("videoId")
                ?.takeIf { it.isNotBlank() }
                ?: findStringByKey(obj, "videoId")
                ?: return@collectMusicResponsiveItems
            if (!seen.add(vid)) return@collectMusicResponsiveItems
            val flex = obj.optJSONArray("flexColumns") ?: return@collectMusicResponsiveItems
            val title = readFlexRuns(flex, 0)?.trim().orEmpty()
            if (title.isBlank()) return@collectMusicResponsiveItems
            val subRuns = readFlexRuns(flex, 1).orEmpty()
            val artist = subRuns.split("•")
                .map { it.trim() }
                .firstOrNull { it.isNotBlank() && !it.equals("Song", true) && !it.equals("Video", true) && !it.equals("Single", true) }
                ?: "Unknown Artist"
            val thumb = upgradeThumb(readBestThumb(obj), vid)
            out.add(Track(id = vid, title = title, artist = artist, coverUrl = thumb))
        }
        return out.take(24)
    }

    private fun parseTracksFromNext(json: JSONObject, excludeId: String): List<Track> {
        val out = mutableListOf<Track>()
        val seen = mutableSetOf(excludeId)
        collectByKey(json, "playlistPanelVideoRenderer") { obj ->
            val vid = obj.optString("videoId")
            if (vid.isBlank() || !seen.add(vid)) return@collectByKey
            val title = joinRuns(obj.optJSONObject("title")).trim()
            if (title.isBlank()) return@collectByKey
            val byline = joinRuns(obj.optJSONObject("shortBylineText"))
            val artist = byline.substringBefore("•").trim().ifBlank { "Unknown Artist" }
            val thumb = upgradeThumb(readBestThumb(obj), vid)
            out.add(Track(id = vid, title = title, artist = artist, coverUrl = thumb))
        }
        return out.take(25)
    }

    private fun collectMusicResponsiveItems(node: Any?, onItem: (JSONObject) -> Unit) {
        collectByKey(node, "musicResponsiveListItemRenderer", onItem)
    }

    private fun collectByKey(node: Any?, key: String, onItem: (JSONObject) -> Unit) {
        when (node) {
            is JSONObject -> {
                val target = node.optJSONObject(key)
                if (target != null) onItem(target)
                val it = node.keys()
                while (it.hasNext()) {
                    val k = it.next()
                    if (k != key) collectByKey(node.opt(k), key, onItem)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) collectByKey(node.opt(i), key, onItem)
            }
        }
    }

    private fun findStringByKey(node: Any?, key: String): String? {
        when (node) {
            is JSONObject -> {
                val v = node.optString(key)
                if (v.isNotBlank() && v.length == 11) return v
                val it = node.keys()
                while (it.hasNext()) {
                    val found = findStringByKey(node.opt(it.next()), key)
                    if (found != null) return found
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    val found = findStringByKey(node.opt(i), key)
                    if (found != null) return found
                }
            }
        }
        return null
    }

    private fun readFlexRuns(flex: JSONArray, index: Int): String? {
        val col = flex.optJSONObject(index)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer") ?: return null
        return joinRuns(col.optJSONObject("text"))
    }

    private fun joinRuns(textObj: JSONObject?): String {
        val runs = textObj?.optJSONArray("runs") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until runs.length()) {
            sb.append(runs.optJSONObject(i)?.optString("text") ?: "")
        }
        return sb.toString()
    }

    private fun readBestThumb(obj: JSONObject): String {
        val thumbs = obj.optJSONObject("thumbnail")
            ?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
            ?: obj.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
            ?: return ""
        return if (thumbs.length() > 0) thumbs.optJSONObject(thumbs.length() - 1)?.optString("url").orEmpty() else ""
    }

    private fun upgradeThumb(raw: String, videoId: String): String {
        if (raw.contains("googleusercontent.com") || raw.contains("ggpht.com")) {
            return raw.replace(Regex("=w\\d+-h\\d+[^&\\s]*"), "=w544-h544-p-l90-rj")
        }
        if (raw.isNotBlank()) return raw
        return "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
    }
}
