package app.wayside.core

/**
 * What Live TV does when a stream breaks. On mobile data most breaks are the connection, not the channel: the
 * same link gets another chance before the next one, and with no network at all nothing is tried or blamed.
 */
object LiveRecovery {
    enum class Step { WAIT, RETRY, NEXT }

    /** Times the same link is opened again, once it has played, before moving on. */
    const val SAME_LINK_TRIES = 3

    /** [played]: this link has shown a picture. [refused]: the server said no, which asking again won't change. */
    fun next(online: Boolean, played: Boolean, refused: Boolean, tries: Int): Step = when {
        !online -> Step.WAIT
        refused || !played || tries >= SAME_LINK_TRIES -> Step.NEXT
        else -> Step.RETRY
    }

    /** HTTP answers that stay the same however often they are asked (404, 408 and 429 often pass). */
    fun isRefusal(status: Int) = status in 400..499 && status != 404 && status != 408 && status != 429
}
