package app.wayside.core

/**
 * Which of the car screen's screens is in front, whether something fills the whole car screen, and so which of
 * Wayside's own chrome (sidebar, web title bar, full-screen buttons) goes with it. No Android here: CarUi draws it.
 */
class CarScreens {
    enum class Screen { HOME, WEB, TV, VIDEOS, MEDIA, MIRROR }

    var front = Screen.HOME
        private set
    /** Wayside's "Fill screen": the page's video covers the car screen. Web pages only. */
    var webFull = false
        set(v) { field = v && front == Screen.WEB }
    /** A Live TV channel playing over the whole car screen. */
    var tvFull = false
        set(v) { field = v && front == Screen.TV }
    /** The site's own full screen (its ⛶ button). */
    var pageFull = false

    /** Another screen comes to the front: nothing from the one before stays filling the car screen. */
    fun show(screen: Screen) {
        front = screen
        webFull = webFull
        tvFull = tvFull
        pageFull = false
    }

    val sidebarShown get() = !(webFull || tvFull || pageFull)
    val webBarShown get() = !webFull
    val fillButtonsShown get() = webFull

    /**
     * Whether Back has somewhere to go. At home, Back returns to the page behind it ([pageBehind]); with none, the
     * car screen may close.
     */
    fun hasBack(pageBehind: Boolean) = pageFull || webFull || front != Screen.HOME || pageBehind
}
