package app.wayside.tv

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/**
 * Reads a backup file made by the Cable TV app and works out what Wayside can use from it.
 * Plain logic, no Android. The file holds passwords in plain text: nothing here may log or quote it.
 */
object CableTvBackup {
    class Rejected(val newerVersion: Boolean) : Exception()

    class Login(val type: String, val url: String, val user: String, val pass: String, val epgUrl: String)
    class Jellyfin(val url: String, val token: String, val userId: String)
    /** A Cable TV channel id. [name] is only known for some channels and is "" otherwise. */
    data class Favourite(val id: String, val name: String)

    class Data(val logins: List<Login>, val jellyfin: Jellyfin?, val favourites: List<Favourite>, val hasStalker: Boolean)

    /** A favourite still waiting for its channel to load. [sourceId] is the Wayside playlist it belongs to. */
    data class Pending(val id: String, val name: String, val sourceId: String)

    /** [ids] maps a login type ("xtream", "m3u") to the Wayside playlist that now holds it. */
    class Merge(val sources: List<SourceCfg>, val ids: Map<String, String>, val added: Int, val existing: Int)

    fun parse(text: String): Data {
        // The JSON library's error messages can quote the file, so they are dropped here.
        val root = try { JSONObject(text.removePrefix("\uFEFF")) } catch (e: Exception) { throw Rejected(false) }
        if (root.optString("app") != "cabletv") throw Rejected(false)
        if (root.optInt("schema", -1) != 1) throw Rejected(true)
        val all = root.optJSONObject("sharedPrefs") ?: throw Rejected(false)

        fun value(prefs: String, key: String): Any? = all.optJSONObject(prefs)?.optJSONObject(key)?.opt("value")
        fun str(prefs: String, key: String) = (value(prefs, key) as? String).orEmpty().trim()
        fun setting(key: String) = str(SETTINGS, key)

        val profile = activeProfile(str(PROFILES, "active_profile"), str(PROFILES, "profile_list"))

        val server = setting("xtream_server")
        val user = setting("xtream_user")
        val pass = setting("xtream_pass")
        val hasXtream = server.isNotEmpty() && user.isNotEmpty() && pass.isNotEmpty()
        val m3u = setting("m3u_url")

        // Wayside keeps one guide per playlist, and an Xtream login has its own guide built in:
        // a typed guide link goes to the M3U playlist first, a second one to the Xtream login.
        val guides = setting("epg_url").split(Regex("[,\\s]+"))
            .filter { it.startsWith("http://", true) || it.startsWith("https://", true) }.distinct()
        val m3uGuide = if (m3u.isNotEmpty()) guides.getOrElse(0) { "" } else ""
        val xtreamGuide = guides.getOrElse(if (m3u.isNotEmpty()) 1 else 0) { "" }

        val logins = ArrayList<Login>()
        if (hasXtream) logins += Login("xtream", serverAddress(server), user, pass, xtreamGuide)
        if (m3u.isNotEmpty()) logins += Login("m3u", m3u, "", "", m3uGuide)

        // A profile can have its own Jellyfin sign-in; otherwise it uses the household one.
        val own = setting("jf_token_$profile") to setting("jf_user_$profile")
        val (token, userId) = if (own.first.isNotEmpty() && own.second.isNotEmpty()) own
            else setting("jellyfin_token") to setting("jellyfin_user_id")
        val jfServer = setting("jellyfin_server")
        val jellyfin = if (jfServer.isNotEmpty() && token.isNotEmpty() && userId.isNotEmpty())
            Jellyfin(withScheme(jfServer), token, userId) else null

        val state = if (profile == DEFAULT_PROFILE) "cabletv_user_state" else "cabletv_user_state_$profile"
        val names = channelNames(str("cabletv_lineup_secure", "doc"), str(state, "reminders"))
        val favArray = value(state, "favorites") as? JSONArray ?: JSONArray()
        val favourites = (0 until favArray.length()).map { favArray.optString(it) }
            .filter { it.isNotEmpty() }.distinct().map { Favourite(it, names[it].orEmpty()) }

        val stalker = setting("stalker_url").isNotEmpty() && setting("stalker_mac").isNotEmpty()
        return Data(logins, jellyfin, favourites, stalker)
    }

    private fun activeProfile(id: String, listJson: String): String {
        val known = try {
            val a = JSONArray(listJson)
            (0 until a.length()).any { a.getJSONObject(it).optString("id") == id }
        } catch (e: Exception) { false }
        return if (known) id else DEFAULT_PROFILE
    }

    /** Channel id to name, from the two places Cable TV writes both down: the lineup and reminders. */
    private fun channelNames(lineup: String, reminders: String): Map<String, String> {
        val out = HashMap<String, String>()
        try {
            val a = JSONObject(lineup).getJSONObject("assignments")
            a.keys().forEach { id -> a.optJSONObject(id)?.optString("name")?.takeIf { it.isNotBlank() }?.let { out[id] = it } }
        } catch (e: Exception) {}
        try {
            val a = JSONArray(reminders)
            for (i in 0 until a.length()) a.optJSONObject(i)?.let { r ->
                val id = r.optString("channel"); val name = r.optString("name")
                if (id.isNotEmpty() && name.isNotBlank()) out[id] = name
            }
        } catch (e: Exception) {}
        return out
    }

    private fun withScheme(address: String): String {
        val t = address.trim().trimEnd('/')
        return if (t.contains("://")) t.substringBefore("://").lowercase() + "://" + t.substringAfter("://") else "http://$t"
    }

    /** "host:8080/player_api.php?…" or a pasted get.php link becomes "http://host:8080". */
    fun serverAddress(address: String): String =
        withScheme(address.substringBefore('?').substringBefore('#'))
            .replace(Regex("/(player_api|get|xmltv)\\.php$", RegexOption.IGNORE_CASE), "").trimEnd('/')

    // ---------- playlists ----------

    private fun identity(type: String, url: String, user: String) =
        if (type == "xtream") "x|${url.trimEnd('/').lowercase()}|$user" else "m|${url.trim()}"

    /** Adds the logins to the playlists. One that is already there is kept, with the backup's password and any missing guide. */
    fun merge(current: List<SourceCfg>, logins: List<Login>, newId: () -> String): Merge {
        val list = current.toMutableList()
        val ids = HashMap<String, String>()
        var added = 0; var existing = 0
        for (l in logins) {
            val i = list.indexOfFirst { it.type == l.type && identity(it.type, it.url, it.user) == identity(l.type, l.url, l.user) }
            if (i >= 0) {
                val s = list[i]
                list[i] = s.copy(pass = if (l.type == "xtream") l.pass else s.pass, epgUrl = s.epgUrl.ifBlank { l.epgUrl })
                ids[l.type] = s.id; existing++
            } else {
                val name = if (l.type == "m3u" && logins.size > 1) "Cable TV (M3U)" else "Cable TV"
                val s = SourceCfg(newId(), name, l.type, l.url, l.user, l.pass, l.epgUrl)
                list += s; ids[l.type] = s.id; added++
            }
        }
        return Merge(list, ids, added, existing)
    }

    // ---------- favourites ----------

    /** Ties each favourite to the playlist its id comes from. Stalker ids ("stk:…") have nowhere to go. */
    fun pending(favourites: List<Favourite>, ids: Map<String, String>): List<Pending> = favourites.mapNotNull { f ->
        val type = when {
            f.id.startsWith("m3u:") -> "m3u"
            f.id.all { it.isDigit() } -> "xtream"
            else -> return@mapNotNull null
        }
        ids[type]?.let { Pending(f.id, f.name, it) }
    }

    /**
     * Finds the favourites among the loaded channels. Returns the keys of the channels found, and the
     * favourites still not found.
     *
     * Cable TV's id is the stream number for Xtream, and "m3u:" plus the start of the SHA-1 of the
     * stream address for M3U (with "#2" and so on for repeats), so both are read off Wayside's links.
     * When that fails and the name is known, the name must match exactly one channel of the playlist.
     */
    fun match(pending: List<Pending>, channels: List<Channel>): Pair<List<String>, List<Pending>> {
        if (pending.isEmpty()) return emptyList<String>() to pending
        val wanted = pending.groupBy { it.sourceId to it.id.substringBefore('#') }
        val m3uSources = pending.filter { it.id.startsWith("m3u:") }.map { it.sourceId }.toSet()
        val xtreamSources = pending.filterNot { it.id.startsWith("m3u:") }.map { it.sourceId }.toSet()
        val keys = LinkedHashSet<String>()
        val found = HashSet<Pending>()
        fun take(sourceId: String, id: String, key: String) {
            wanted[sourceId to id]?.let { found += it; keys += key }
        }
        for (ch in channels) for (v in ch.variants) {
            if (v.sourceId in xtreamSources) take(v.sourceId, streamNumber(v.url), ch.key)
            if (v.sourceId in m3uSources) {
                take(v.sourceId, m3uId(v.url), ch.key)
                if ('|' in v.url) take(v.sourceId, m3uId(v.url.substringBefore('|')), ch.key)
            }
        }
        for (p in pending) {
            if (p in found || p.name.isBlank()) continue
            val name = Countries.keyOf(Countries.cleanName(p.name), "").substringAfter(':')
            if (name.isEmpty()) continue
            var hits = channels.filter { ch -> ch.key.substringAfter(':') == name && ch.variants.any { it.sourceId == p.sourceId } }
            if (hits.size > 1) Countries.detect("", p.name, "").let { c -> hits = hits.filter { it.country == c } }
            hits.singleOrNull()?.let { found += p; keys += it.key }
        }
        return keys.toList() to pending.filterNot { it in found }
    }

    /** ".../live/user/pass/123.m3u8" is stream 123. */
    fun streamNumber(url: String): String =
        url.substringBefore('|').substringBefore('?').substringAfterLast('/').substringBefore('.')

    /** The id Cable TV gives an M3U channel with this stream address. */
    fun m3uId(url: String): String = "m3u:" + MessageDigest.getInstance("SHA-1").digest(url.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 0xFF) }.take(16)

    private const val SETTINGS = "cabletv_secure_prefs"
    private const val PROFILES = "cabletv_profiles"
    private const val DEFAULT_PROFILE = "default"
}
