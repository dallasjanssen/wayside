package app.layby

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.isTrue
import org.junit.jupiter.api.Test

class WaysideTest {
    private fun hook(a: String): String? { val u = java.net.URI(a); return GarageButton.check(a, u.scheme.orEmpty() to u.host.orEmpty(), u.path.orEmpty()) }

    @Test fun everyTextShowsThisAppsName() {
        assertThat(tr("Welcome to Layby")).isEqualTo("Welcome to Wayside")
        assertThat(tr("Layby %1\$s is out", "2")).isEqualTo("Wayside 2 is out")
    }

    @Test fun garageTakesOnlySafeWebhooks() {
        assertThat(hook("https://ha.example.com/api/webhook/abc")).isNull()
        assertThat(hook("http://192.168.1.20:8123/api/webhook/abc")).isNull()
        assertThat(hook("http://ha.example.com/api/webhook/abc")).isNotNull()
        assertThat(hook("https://ha.example.com/api/webhook/")).isNotNull()
        assertThat(hook("https://ha.example.com/")).isNotNull()
        assertThat(hook("")).isNotNull()
    }

    @Test fun homeAddresses() {
        listOf("10.0.0.2", "192.168.0.9", "172.16.0.1", "172.31.9.9", "ha.local").forEach { assertThat(GarageButton.isHome(it)).isTrue() }
        listOf("172.32.0.1", "8.8.8.8", "ha.example.com", "192.169.0.1").forEach { assertThat(GarageButton.isHome(it)).isFalse() }
    }

    @Test fun qualityFollowsTheNetwork() {
        assertThat(MediaServers.kbps("auto", metered = true)).isEqualTo(4000)
        assertThat(MediaServers.kbps("auto", metered = false)).isNull()
        assertThat(MediaServers.kbps("original", metered = true)).isNull()
        assertThat(MediaServers.kbps("2000", metered = false)).isEqualTo(2000)
    }

    @Test fun convertedStreamIsPlayableEverywhere() {
        val u = MediaServers.hlsUrl("https://jf.example.com", "id1", "tok", "dev", "ses", 4000)
        assertThat(u).contains("/Videos/id1/master.m3u8?")
        assertThat(u).contains("PlaySessionId=ses")
        assertThat(u).contains("VideoCodec=h264")
        assertThat(u).contains("VideoBitrate=3808000")
        assertThat(u).contains("MaxWidth=1280")
    }
}
