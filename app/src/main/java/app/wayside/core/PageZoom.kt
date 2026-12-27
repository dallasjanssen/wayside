package app.wayside.core

/**
 * How far web pages are shrunk on the car screen. Car screens are wide but very short, so at full size a page's
 * video controls often fall below the bottom edge. A shrunk page is laid out bigger and drawn smaller.
 */
object PageZoom {
    /** The sizes the − and + buttons step through, in percent. */
    val STEPS = listOf(40, 50, 60, 67, 75, 85, 100)

    /** The page height, in dp, that the automatic size aims for. */
    private const val AUTO_HEIGHT = 540f

    /** The automatic size never goes below this: text must stay readable from the driver's seat. */
    private const val AUTO_MIN = 50

    /** The size for a page area [heightDp] tall, when the user hasn't chosen one. */
    fun auto(heightDp: Float): Int {
        if (heightDp <= 0f) return 100
        val wanted = heightDp / AUTO_HEIGHT * 100f
        return STEPS.lastOrNull { it >= AUTO_MIN && it <= wanted } ?: AUTO_MIN
    }

    /** The next size from [current]: up for bigger, down for smaller. Stays put at either end. */
    fun step(current: Int, bigger: Boolean): Int =
        (if (bigger) STEPS.firstOrNull { it > current } else STEPS.lastOrNull { it < current }) ?: current
}
