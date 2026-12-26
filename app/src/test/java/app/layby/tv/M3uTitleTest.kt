package app.layby.tv

import assertk.assertThat
import assertk.assertions.isEqualTo
import org.junit.jupiter.api.Test

/** Titles of M3U entries (#EXTINF lines), commas and quotes included. */
class M3uTitleTest {
    @Test fun plain() { assertThat(M3uTitle.of("#EXTINF:-1 tvg-id=\"rai1.it\" group-title=\"Italia\",Rai 1 HD")).isEqualTo("Rai 1 HD") }
    @Test fun commasInTheTitle() {
        assertThat(M3uTitle.of("#EXTINF:-1 group-title=\"Film\",Il buono, il brutto, il cattivo (1966)")).isEqualTo("Il buono, il brutto, il cattivo (1966)")
    }
    @Test fun commaInsideAnAttribute() {
        assertThat(M3uTitle.of("#EXTINF:-1 tvg-name=\"News, 24\" group-title=\"News, World\",News 24")).isEqualTo("News 24")
    }
    @Test fun noAttributes() { assertThat(M3uTitle.of("#EXTINF:-1,Canale 5")).isEqualTo("Canale 5") }
    @Test fun noComma() { assertThat(M3uTitle.of("#EXTINF:-1 tvg-name=\"X\"")).isEqualTo("") }
    @Test fun emptyTitle() { assertThat(M3uTitle.of("#EXTINF:-1 tvg-name=\"X\",")).isEqualTo("") }
    @Test fun nonLatin() { assertThat(M3uTitle.of("#EXTINF:-1,Первый канал, HD")).isEqualTo("Первый канал, HD") }
    @Test fun gluedEntryIsCutBeforehand() {
        // The loader cuts a glued next entry off the link line, and the info line carries only its own title.
        assertThat(M3uTitle.of("#EXTINF:-1,Rai 2")).isEqualTo("Rai 2")
    }
    @Test fun legacyKeepsTheOldBehaviour() { assertThat(M3uTitle.legacy("#EXTINF:-1,Il buono, il brutto, il cattivo")).isEqualTo("il cattivo") }
}
