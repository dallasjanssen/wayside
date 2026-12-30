package app.wayside.core

import app.wayside.core.CarScreens.Screen
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import org.junit.jupiter.api.Test

class CarScreensTest {
    private fun on(screen: Screen) = CarScreens().apply { show(screen) }

    @Test fun leavingAFilledPageClearsFullScreen() {
        val s = on(Screen.WEB).apply { webFull = true }
        assertThat(s.sidebarShown).isFalse()
        assertThat(s.webBarShown).isFalse()
        assertThat(s.fillButtonsShown).isTrue()
        s.show(Screen.TV)
        assertThat(s.webFull).isFalse()
        assertThat(s.sidebarShown).isTrue()
        assertThat(s.webBarShown).isTrue()
        assertThat(s.fillButtonsShown).isFalse()
    }

    @Test fun onlyTheScreenInFrontCanFillTheCar() {
        val s = on(Screen.TV).apply { webFull = true }
        assertThat(s.webFull).isFalse()
        s.show(Screen.HOME)
        s.tvFull = true
        assertThat(s.sidebarShown).isTrue()
    }

    @Test fun leavingLiveTvBringsTheSidebarBack() {
        val s = on(Screen.TV).apply { tvFull = true }
        assertThat(s.sidebarShown).isFalse()
        s.show(Screen.HOME)
        assertThat(s.sidebarShown).isTrue()
    }

    @Test fun backAtHomeGoesOnlyToAPageBehind() {
        val s = on(Screen.HOME)
        assertThat(s.hasBack(pageBehind = true)).isEqualTo(true)
        assertThat(s.hasBack(pageBehind = false)).isEqualTo(false)
    }

    @Test fun backAlwaysLeavesAnyOtherScreen() {
        Screen.entries.filter { it != Screen.HOME }.forEach { assertThat(on(it).hasBack(pageBehind = false)).isTrue() }
    }
}
