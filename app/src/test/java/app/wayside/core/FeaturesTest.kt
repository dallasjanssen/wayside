package app.wayside.core

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isTrue
import org.junit.jupiter.api.Test

class FeaturesTest {
    @Test fun everySectionHasAFamily() {
        val sections = listOf("b:tv", "b:music", "x:streaming", "x:continue", "b:media", "b:videos", "b:books",
            "b:spaceship", "b:saver", "x:phone", "x:sport")
        sections.forEach { k -> assertThat(Features.ALL.any { it.key == k }).isTrue() }
    }
    @Test fun tilesFollowTheirSection() {
        assertThat(Features.familyOf("s:https://a.example")).isEqualTo(Family.WATCH)
        assertThat(Features.familyOf("a:com.example")).isEqualTo(Family.HOME)
        assertThat(Features.familyOf("b:music")).isEqualTo(Family.LISTEN)
    }
    @Test fun sectionsOffAreLeftOut() {
        assertThat(Features.inFamily(Family.RELAX, setOf("b:saver")).map { it.key }).isEqualTo(listOf("b:spaceship", "b:pause"))
    }
    @Test fun carKind() {
        assertThat(CarKind.from("ev").charging).isTrue()
        assertThat(CarKind.from("phev").fuelPrices).isTrue()
        assertThat(CarKind.from(null)).isEqualTo(CarKind.UNSET)
        assertThat(CarKind.suggest(electric = true, combustion = true)).isEqualTo(CarKind.PLUG_IN)
    }
}
