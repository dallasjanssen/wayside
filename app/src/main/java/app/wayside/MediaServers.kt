package app.wayside

import android.content.Context
import android.net.Uri
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * "My media": your own Jellyfin server. You sign in once on the phone;
 * Wayside keeps the server address, your user id and an access token (never the password) on the phone.
 */
class AuthError(msg: String) : IllegalStateException(msg)

object MediaServers {
    private const val KEY = "media_servers"

    data class Server(val id: String, val name: String, val url: String, val userId: String, val token: String, val user: String) {
        fun json(): JSONObject = JSONObject().put("id", id).put("name", name).put("url", url).put("userId", userId).put("token", token).put("user", user)
    }

    fun all(c: Context): List<Server> = try {
        val a = JSONArray(Prefs.sp(c).getString(KEY, "[]"))
        (0 until a.length()).map { a.getJSONObject(it) }.map { Server(it.getString("id"), it.optString("name"), it.getString("url"), it.getString("userId"), it.getString("token"), it.optString("user")) }
    } catch (e: Exception) { emptyList() }

    private fun save(c: Context, list: List<Server>) { Prefs.sp(c).edit().putString(KEY, JSONArray().apply { list.forEach { put(it.json()) } }.toString()).apply() }
    fun remove(c: Context, id: String) = save(c, all(c).filter { it.id != id })
    fun byId(c: Context, id: String?) = all(c).firstOrNull { it.id == id }

    private fun deviceId(c: Context): String = Prefs.sp(c).getString("media_device_id", null)
        ?: java.util.UUID.randomUUID().toString().also { Prefs.sp(c).edit().putString("media_device_id", it).apply() }

    private fun authHeader(c: Context, token: String? = null) =
        "MediaBrowser Client=\"Wayside\", Device=\"${Build.MODEL.replace("\"", "")}\", DeviceId=\"${deviceId(c)}\", Version=\"${Updates.current(c)}\"" + (token?.let { ", Token=\"$it\"" } ?: "")

    /** "nas.local:8096" → "http://nas.local:8096"; no trailing slash. */
    fun normalise(address: String): String {
        var u = address.trim().trimEnd('/')
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "http://$u"
        return u
    }

    private fun call(c: Context, method: String, url: String, token: String?, body: JSONObject? = null): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method; connectTimeout = 10_000; readTimeout = 20_000
            setRequestProperty("Accept", "application/json")
            // Older Jellyfin versions read these older header names.
            setRequestProperty("X-Emby-Authorization", authHeader(c, token))
            setRequestProperty("Authorization", authHeader(c, token))
            token?.let { setRequestProperty("X-Emby-Token", it) }
            if (body != null) { doOutput = true; setRequestProperty("Content-Type", "application/json") }
        }
        try {
            body?.let { b -> conn.outputStream.use { it.write(b.toString().toByteArray()) } }
            val code = conn.responseCode
            if (code == 401 || code == 403) throw AuthError(tr("Wrong username or password"))
            if (code !in 200..299) throw IllegalStateException(tr("The server answered %1\$s", code))
            return (conn.inputStream ?: return "").bufferedReader().readText()
        } finally { conn.disconnect() }
    }

    /** Signs in and saves the server. Runs on a background thread; returns the saved server or throws with a readable message. */
    fun signIn(c: Context, address: String, user: String, pass: String): Server {
        val base = normalise(address)
        val body = JSONObject().put("Username", user).put("Pw", pass)
        // Jellyfin sometimes sits under /jellyfin behind a proxy; try both.
        val tries = listOf(base, "$base/jellyfin")
        var last: Exception? = null
        for (b in tries) {
            try {
                val o = JSONObject(call(c, "POST", "$b/Users/AuthenticateByName", null, body))
                val token = o.getString("AccessToken"); val uid = o.getJSONObject("User").getString("Id")
                val name = try { JSONObject(call(c, "GET", "$b/System/Info/Public", null)).optString("ServerName") } catch (e: Exception) { "" }
                val s = Server(java.util.UUID.randomUUID().toString(), name.ifBlank { Uri.parse(base).host ?: base }, b, uid, token, user)
                save(c, all(c).filter { !(it.url == b && it.userId == uid) } + s)
                return s
            } catch (e: AuthError) { throw e } catch (e: Exception) { last = e }
        }
        throw IllegalStateException(tr("Couldn't reach the server. Check the address and that the phone can reach it (same Wi-Fi, or a public address).") + (last?.message?.let { "\n($it)" } ?: ""))
    }

    /** Keeps a sign-in made elsewhere (the Cable TV import). False when that user on that server is already here. */
    fun addSignedIn(c: Context, address: String, userId: String, token: String): Boolean {
        val url = normalise(address)
        if (all(c).any { it.url.removeSuffix("/jellyfin").equals(url.removeSuffix("/jellyfin"), true) && it.userId == userId }) return false
        save(c, all(c) + Server(java.util.UUID.randomUUID().toString(), Uri.parse(url).host ?: url, url, userId, token, ""))
        return true
    }

    // ---- browsing ----
    data class Item(val id: String, val name: String, val type: String, val sub: String, val runTicks: Long, val posTicks: Long, val isFolder: Boolean, val mediaType: String, val imageTag: String?, val seriesName: String?)

    private const val FIELDS = "Fields=PrimaryImageAspectRatio,ProductionYear,SeriesName,UserData,RunTimeTicks&EnableImageTypes=Primary&ImageTypeLimit=1"

    private fun items(c: Context, s: Server, path: String): List<Item> {
        val o = JSONObject(call(c, "GET", s.url + path, s.token))
        val arr = o.optJSONArray("Items") ?: JSONArray()
        return (0 until arr.length()).map { i ->
            val it = arr.getJSONObject(i)
            val ud = it.optJSONObject("UserData")
            val type = it.optString("Type")
            val year = it.optInt("ProductionYear", 0)
            val sub = when (type) {
                "Episode" -> listOfNotNull(it.optString("SeriesName").takeIf { s -> s.isNotBlank() },
                    if (it.has("ParentIndexNumber") && it.has("IndexNumber")) "S${it.optInt("ParentIndexNumber")} E${it.optInt("IndexNumber")}" else null).joinToString(" · ")
                "Audio" -> it.optString("AlbumArtist").ifBlank { (it.optJSONArray("Artists")?.optString(0)) ?: "" }
                else -> if (year > 0) year.toString() else ""
            }
            Item(it.getString("Id"), it.optString("Name"), type, sub, it.optLong("RunTimeTicks", 0), ud?.optLong("PlaybackPositionTicks", 0) ?: 0,
                it.optBoolean("IsFolder", false), it.optString("MediaType"), it.optJSONObject("ImageTags")?.optString("Primary")?.takeIf { t -> t.isNotBlank() }, it.optString("SeriesName").ifBlank { null })
        }
    }

    fun resume(c: Context, s: Server) = items(c, s, "/Users/${s.userId}/Items/Resume?Limit=16&MediaTypes=Video&$FIELDS")
    fun nextUp(c: Context, s: Server) = try { items(c, s, "/Shows/NextUp?UserId=${s.userId}&Limit=16&$FIELDS") } catch (e: Exception) { emptyList() }
    fun libraries(c: Context, s: Server) = items(c, s, "/Users/${s.userId}/Views").filter { it.type == "CollectionFolder" || it.isFolder }
    fun children(c: Context, s: Server, parentId: String): List<Item> = 
        items(c, s, "/Users/${s.userId}/Items?ParentId=$parentId&SortBy=ParentIndexNumber,IndexNumber,SortName&SortOrder=Ascending&Limit=300&$FIELDS")
    fun latest(c: Context, s: Server) = try {
        val arr = JSONArray(call(c, "GET", s.url + "/Users/${s.userId}/Items/Latest?Limit=16&$FIELDS", s.token))
        itemsFromJson(JSONObject().put("Items", arr))
    } catch (e: Exception) { emptyList() }
    private fun itemsFromJson(o: JSONObject): List<Item> {
        val arr = o.optJSONArray("Items") ?: JSONArray()
        return (0 until arr.length()).map { i -> val it = arr.getJSONObject(i)
            Item(it.getString("Id"), it.optString("Name"), it.optString("Type"), it.optInt("ProductionYear", 0).takeIf { y -> y > 0 }?.toString() ?: it.optString("SeriesName"),
                it.optLong("RunTimeTicks", 0), it.optJSONObject("UserData")?.optLong("PlaybackPositionTicks", 0) ?: 0, it.optBoolean("IsFolder", false), it.optString("MediaType"),
                it.optJSONObject("ImageTags")?.optString("Primary")?.takeIf { t -> t.isNotBlank() }, it.optString("SeriesName").ifBlank { null }) }
    }

    fun imageUrl(s: Server, it: Item, height: Int = 360): String? =
        if (it.imageTag == null) null else "${s.url}/Items/${it.id}/Images/Primary?maxHeight=$height&quality=85&tag=${it.imageTag}&ApiKey=${s.token}"

    /** A wide picture for the home's row: an episode's own still, else the film's backdrop. Null = use the poster. */
    fun wideImageUrl(s: Server, it: Item): String? = when {
        it.type == "Episode" -> null
        else -> "${s.url}/Items/${it.id}/Images/Backdrop?maxWidth=480&quality=80&ApiKey=${s.token}"
    }

    /** What the player opens: the file as it is, or a lighter version the server makes on the way ([session] set). */
    class Stream(val url: String, val session: String? = null)

    // ---- quality ----
    private const val QUALITY = "media_quality"
    /** Settings value to what it means; numbers are kbit/s. */
    val QUALITIES = listOf("auto" to "Automatic", "original" to "Original file", "8000" to "High · 8 Mbps", "4000" to "Medium · 4 Mbps", "2000" to "Low · 2 Mbps")
    fun quality(c: Context): String = Prefs.sp(c).getString(QUALITY, "auto").takeIf { q -> QUALITIES.any { it.first == q } } ?: "auto"
    fun setQuality(c: Context, q: String) = Prefs.sp(c).edit().putString(QUALITY, q).apply()

    /** The bitrate to ask for in kbit/s, or null for the original file. Pure, for tests. */
    internal fun kbps(quality: String, metered: Boolean): Int? = when (quality) { "original" -> null; "auto" -> if (metered) 4000 else null; else -> quality.toIntOrNull() }
    private fun metered(c: Context) = try { c.getSystemService(android.net.ConnectivityManager::class.java).isActiveNetworkMetered } catch (_: Exception) { true }

    fun canTranscode(it: Item) = it.mediaType != "Audio" && it.type != "Audio"

    /** [convert]: the phone couldn't play the original, so the server converts it whatever the setting. */
    fun stream(c: Context, s: Server, it: Item, convert: Boolean = false): Stream {
        if (!canTranscode(it)) return Stream(streamUrl(s, it))
        val kbps = kbps(quality(c), metered(c)) ?: if (convert) 8000 else return Stream(streamUrl(s, it))
        val session = java.util.UUID.randomUUID().toString().replace("-", "")
        return Stream(hlsUrl(s.url, it.id, s.token, deviceId(c), session, kbps), session)
    }

    /** HLS in H.264 with stereo AAC: every phone plays it. H.264 that already fits is passed on without converting. */
    internal fun hlsUrl(base: String, id: String, token: String, device: String, session: String, kbps: Int): String =
        "$base/Videos/$id/master.m3u8?MediaSourceId=$id&ApiKey=$token&DeviceId=$device&PlaySessionId=$session" +
            "&VideoCodec=h264&AudioCodec=aac&TranscodingMaxAudioChannels=2&SegmentContainer=ts" +
            "&VideoBitrate=${(kbps - 192) * 1000}&AudioBitrate=192000&MaxWidth=${if (kbps >= 8000) 1920 else 1280}"

    /** Tells the server it can stop converting, so it doesn't work on for nobody. */
    fun stopConverting(c: Context, s: Server, session: String) {
        val url = "${s.url}/Videos/ActiveEncodings?deviceId=${deviceId(c)}&playSessionId=$session"
        Net.io.execute { try { call(c, "DELETE", url, s.token) } catch (_: Exception) {} }
    }

    /** The file as it is, which the phone's player opens directly. */
    private fun streamUrl(s: Server, it: Item): String =
        if (it.mediaType == "Audio" || it.type == "Audio") "${s.url}/Audio/${it.id}/stream?static=true&ApiKey=${s.token}"
        else "${s.url}/Videos/${it.id}/stream?static=true&ApiKey=${s.token}"

    // ---- telling the server what's playing, so "continue watching" stays in step on your TV too ----
    fun reportStart(c: Context, s: Server, id: String, posMs: Long, session: String? = null) = report(c, s, "/Sessions/Playing", id, posMs, false, session)
    fun reportProgress(c: Context, s: Server, id: String, posMs: Long, paused: Boolean, session: String? = null) = report(c, s, "/Sessions/Playing/Progress", id, posMs, paused, session)
    fun reportStopped(c: Context, s: Server, id: String, posMs: Long, session: String? = null) {
        report(c, s, "/Sessions/Playing/Stopped", id, posMs, false, session)
        if (session != null) stopConverting(c, s, session)
    }
    private fun report(c: Context, s: Server, path: String, id: String, posMs: Long, paused: Boolean, session: String?) {
        val body = JSONObject().put("ItemId", id).put("PositionTicks", posMs * 10_000).put("IsPaused", paused).put("CanSeek", true).put("PlayMethod", if (session != null) "Transcode" else "DirectStream").apply { if (session != null) put("PlaySessionId", session) }
        Net.io.execute { try { call(c, "POST", s.url + path, s.token, body) } catch (e: Exception) {} }
    }
}
