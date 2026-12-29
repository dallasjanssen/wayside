package app.wayside

import app.wayside.tv.Countries
import assertk.assertThat
import assertk.assertions.isEqualTo
import org.junit.jupiter.api.Test

class LiveQualityTest {
    @Test fun lightOrderStartsAtHd() {
        assertThat(listOf("4K", "SD", "FHD", "", "HD").sortedBy { Countries.lightRank(it) }).isEqualTo(listOf("HD", "", "SD", "FHD", "4K"))
    }

    @Test fun hevcAloneIsNotHd() {
        assertThat(Countries.weight("HEVC")).isEqualTo(Countries.weight(""))
    }
}
