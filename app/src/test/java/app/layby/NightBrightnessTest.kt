package app.layby

import assertk.assertThat
import assertk.assertions.isEqualTo
import org.junit.jupiter.api.Test

/** Brightness at night: each step is brighter than the one before, and the last one doesn't dim. */
class NightBrightnessTest {
    @Test fun beforeIsUnchanged() { assertThat(Night.scaleFor(1)).isEqualTo(0.68f) }
    @Test fun stepsGoUp() { assertThat((0..3).map { Night.scaleFor(it) }.zipWithNext().all { (a, b) -> b > a }).isEqualTo(true) }
    @Test fun lastDoesNotDim() { assertThat(Night.scaleFor(3)).isEqualTo(1f) }
}
