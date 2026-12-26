package app.layby.tv

/**
 * The title of an #EXTINF line: everything after the first comma outside quotes, so a title with commas
 * ("Il buono, il brutto, il cattivo") stays whole and a comma inside an attribute (tvg-name="A, B") doesn't cut it.
 * Before 5.2.0-beta2 the title was what followed the *last* comma; [legacy] gives that, to find the keys saved then.
 */
object M3uTitle {
    fun of(inf: String): String {
        var quoted = false
        for (i in inf.indices) {
            when (inf[i]) {
                '"' -> quoted = !quoted
                ',' -> if (!quoted) return inf.substring(i + 1).trim()
            }
        }
        return ""
    }

    fun legacy(inf: String): String = inf.substringAfterLast(',').trim()
}
