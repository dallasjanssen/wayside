package app.wayside

import app.wayside.tv.CableTvBackup
import app.wayside.tv.Channel
import app.wayside.tv.SourceCfg
import app.wayside.tv.Variant
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import org.json.JSONArray
import org.json.JSONObject
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class CableTvBackupTest {
    private fun prefs(vararg entries: Pair<String, Any>) = JSONObject().apply {
        entries.forEach { (k, v) ->
            put(k, JSONObject().put("type", if (v is List<*>) "string_set" else "string")
                .put("value", if (v is List<*>) JSONArray(v) else v))
        }
    }

    private fun backup(vararg files: Pair<String, JSONObject>) = JSONObject().put("schema", 1).put("app", "cabletv")
        .put("sharedPrefs", JSONObject().apply { files.forEach { put(it.first, it.second) } }).toString()

    private val settings = prefs(
        "xtream_server" to "tv.example.com:8080/", "xtream_user" to "u", "xtream_pass" to "p",
        "m3u_url" to "http://list.example.com/a.m3u", "epg_url" to "http://guide.example.com/x.xml",
        "jellyfin_server" to "nas.local:8096", "jellyfin_token" to "house", "jellyfin_user_id" to "h1",
        "jf_token_kid" to "kidtoken", "jf_user_kid" to "k1",
        "stalker_url" to "http://s.example.com", "stalker_mac" to "00:11",
    )

    @Test fun readsLoginsGuideJellyfinAndTheActiveProfilesFavourites() {
        val d = CableTvBackup.parse(backup(
            "cabletv_secure_prefs" to settings,
            "cabletv_profiles" to prefs("active_profile" to "kid", "profile_list" to """[{"id":"default"},{"id":"kid"}]"""),
            "cabletv_user_state" to prefs("favorites" to listOf("1")),
            "cabletv_user_state_kid" to prefs("favorites" to listOf("42", "stk:9"),
                "reminders" to """[{"channel":"42","name":"UK| News HD"}]"""),
        ))
        assertThat(d.logins.map { it.type }).containsExactly("xtream", "m3u")
        assertThat(d.logins[0].url).isEqualTo("http://tv.example.com:8080")
        assertThat(d.logins[0].epgUrl).isEqualTo("") // keeps the login's own guide
        assertThat(d.logins[1].epgUrl).isEqualTo("http://guide.example.com/x.xml")
        assertThat(d.jellyfin!!.url).isEqualTo("http://nas.local:8096")
        assertThat(d.jellyfin!!.token).isEqualTo("kidtoken")
        assertThat(d.favourites).containsExactly(
            CableTvBackup.Favourite("42", "UK| News HD"), CableTvBackup.Favourite("stk:9", ""))
        assertThat(d.hasStalker).isTrue()
    }

    @Test fun anUnknownProfileFallsBackToTheMainOne() {
        val d = CableTvBackup.parse(backup(
            "cabletv_profiles" to prefs("active_profile" to "gone"),
            "cabletv_user_state" to prefs("favorites" to listOf("7")),
        ))
        assertThat(d.favourites.map { it.id }).containsExactly("7")
        assertThat(d.logins).isEmpty()
        assertThat(d.jellyfin).isNull()
        assertThat(d.hasStalker).isFalse()
    }

    @Test fun rejectsOtherFiles() {
        listOf("not json", "{}", """{"app":"other","schema":1,"sharedPrefs":{}}""").forEach {
            assertThat(assertThrows(CableTvBackup.Rejected::class.java) { CableTvBackup.parse(it) }.newerVersion).isFalse()
        }
        val newer = """{"app":"cabletv","schema":2,"sharedPrefs":{}}"""
        assertThat(assertThrows(CableTvBackup.Rejected::class.java) { CableTvBackup.parse(newer) }.newerVersion).isTrue()
    }

    @Test fun importingAgainAddsNothing() {
        val logins = CableTvBackup.parse(backup("cabletv_secure_prefs" to settings)).logins
        var n = 0
        val first = CableTvBackup.merge(emptyList(), logins) { "id${n++}" }
        val again = CableTvBackup.merge(first.sources, logins) { "id${n++}" }
        assertThat(first.added).isEqualTo(2)
        assertThat(again.added).isEqualTo(0)
        assertThat(again.existing).isEqualTo(2)
        assertThat(again.sources).isEqualTo(first.sources)
        assertThat(again.ids).isEqualTo(first.ids)
    }

    @Test fun anExistingLoginGetsTheNewPassword() {
        val old = SourceCfg("a", "Mine", "xtream", "http://tv.example.com:8080", "u", "old")
        val logins = CableTvBackup.parse(backup("cabletv_secure_prefs" to settings)).logins
        val m = CableTvBackup.merge(listOf(old), logins) { "b" }
        assertThat(m.sources[0].pass).isEqualTo("p")
        assertThat(m.sources[0].name).isEqualTo("Mine")
        assertThat(m.ids["xtream"]).isEqualTo("a")
    }

    private fun channel(key: String, source: String, url: String) =
        Channel(key, key, key.substringBefore(':'), "g").apply { variants += Variant(source, "", url) }

    @Test fun matchesFavouritesByStreamNumberAddressAndName() {
        val channels = listOf(
            channel("UK:one", "x", "http://h/live/u/p/42.m3u8"),
            channel("UK:two", "m", "http://h/two|User-Agent=a"),
            channel("UK:news", "x", "http://h/live/u/p/100.ts"),
            channel("US:news", "x", "http://h/live/u/p/101.ts"),
            channel("UK:other", "z", "http://h/live/u/p/43.ts"), // a playlist that wasn't imported
        )
        val favs = listOf("42", CableTvBackup.m3uId("http://h/two") + "#2", "43", "999", "stk:1")
            .map { CableTvBackup.Favourite(it, if (it == "999") "UK| News HD" else "") }
        val pending = CableTvBackup.pending(favs, mapOf("xtream" to "x", "m3u" to "m"))
        val (keys, left) = CableTvBackup.match(pending, channels)
        assertThat(keys).containsExactly("UK:one", "UK:two", "UK:news")
        assertThat(left.map { it.id }).containsExactly("43")
    }

    @Test fun m3uIdIsTheStartOfTheSha1() {
        assertThat(CableTvBackup.m3uId("abc")).isEqualTo("m3u:a9993e364706816a")
    }
}
