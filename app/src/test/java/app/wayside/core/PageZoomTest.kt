package app.wayside.core

import assertk.assertThat
import assertk.assertions.isEqualTo
import org.junit.jupiter.api.Test

class PageZoomTest {
    @Test fun shortScreensShrinkPagesAndTallOnesDoNot() {
        assertThat(PageZoom.auto(428f)).isEqualTo(75) // 800×480 at 160 dpi, less the bar above the page
        assertThat(PageZoom.auto(360f)).isEqualTo(60)
        assertThat(PageZoom.auto(668f)).isEqualTo(100)
    }

    @Test fun automaticSizeStaysReadable() {
        assertThat(PageZoom.auto(150f)).isEqualTo(50)
    }

    @Test fun unknownHeightLeavesThePageAlone() {
        assertThat(PageZoom.auto(0f)).isEqualTo(100)
    }

    @Test fun buttonsStepAndStopAtTheEnds() {
        assertThat(PageZoom.step(75, bigger = false)).isEqualTo(67)
        assertThat(PageZoom.step(75, bigger = true)).isEqualTo(85)
        assertThat(PageZoom.step(40, bigger = false)).isEqualTo(40)
        assertThat(PageZoom.step(100, bigger = true)).isEqualTo(100)
    }
}
