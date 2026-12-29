package app.wayside.core

import app.wayside.core.LiveRecovery.Step
import assertk.assertThat
import assertk.assertions.isEqualTo
import org.junit.jupiter.api.Test

class LiveRecoveryTest {
    @Test fun noNetworkWaits() {
        assertThat(LiveRecovery.next(online = false, played = true, refused = false, tries = 0)).isEqualTo(Step.WAIT)
    }

    @Test fun aLinkThatPlayedGetsAnotherGoThenTheNextOne() {
        assertThat(LiveRecovery.next(true, played = true, refused = false, tries = 0)).isEqualTo(Step.RETRY)
        assertThat(LiveRecovery.next(true, played = true, refused = false, tries = 3)).isEqualTo(Step.NEXT)
    }

    @Test fun deadOrRefusedLinksMoveOn() {
        assertThat(LiveRecovery.next(true, played = false, refused = false, tries = 0)).isEqualTo(Step.NEXT)
        assertThat(LiveRecovery.next(true, played = true, refused = true, tries = 0)).isEqualTo(Step.NEXT)
        assertThat(LiveRecovery.isRefusal(403)).isEqualTo(true)
        assertThat(LiveRecovery.isRefusal(429)).isEqualTo(false)
    }
}
