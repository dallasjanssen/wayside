package app.wayside

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextClock
import android.widget.TextView
import app.wayside.core.CarScreens
import app.wayside.core.CarScreens.Screen
import java.net.URLEncoder

/** Everything drawn on the car screen: home (continue watching, apps), the browser and the players. */
@SuppressLint("ViewConstructor")
class CarUi(ctx: Context, private val withToolbar: Boolean = false) : FrameLayout(ctx) {

    /** The page on the car screen. Replaced by a fresh one if Android ends the web engine (see [webGone]). */
    var web: PageWebView = PageWebView(ctx)
        private set
    private val tv = app.wayside.tv.TvView(ctx) { url, desk -> open(url, desk) }.apply { visibility = GONE }
    private val home = ScrollView(ctx)
    /** Calm moving background behind the home screen (switch on the phone: Car screen → Moving background). */
    private val ambient = AmbientView(ctx) { home.visibility == VISIBLE && AmbientView.isOn(context) }
    /** Which screen is in front and what fills the car screen; [applyChrome] shows the sidebar and bars to match. */
    private val screens = CarScreens()
    private val homeContent = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    // Declared before the init block that registers it (Kotlin sets properties in order).
    private val watchListener: () -> Unit = { if (home.visibility == VISIBLE) rebuildHome() }
    private val fullscreen = FrameLayout(ctx).apply { setBackgroundColor(Color.BLACK); visibility = GONE }
    /** The Home Assistant button's state, and where it sits on the home's header. */
    private var garage = GarageButton.State.READY
    private var garageBox: FrameLayout? = null
    /**
     * Thin bar above web pages. Android Auto always draws its own round button at the top right (the
     * template requires one); the bar keeps it from covering the page's own buttons, like YouTube's search.
     */
    private val webBar = LinearLayout(ctx)
    private val webBarTitle = TextView(ctx)
    private val pageZoomLabel = TextView(ctx)
    private val signInOnPhone = TextView(ctx)
    /** The page in front zooms by itself (a map), so the car's pinch is passed on as two fingers. */
    var pageOwnsPinch = false; private set
    /** Where the page is on the car screen. */
    fun webBox(): android.graphics.Rect { val l = IntArray(2); web.getLocationInWindow(l); return android.graphics.Rect(l[0], l[1], l[0] + (web.width * web.zoom).toInt(), l[1] + (web.height * web.zoom).toInt()) }

    /** Every 3 s while a service's page is in front: does it show a password box? Then offer to sign in on the phone. */
    private val signInWatch = object : Runnable {
        override fun run() {
            val pageInFront = focusPanel() == null && web.url != null && !withToolbar
            if (!pageInFront) signInOnPhone.visibility = GONE
            else web.evaluateJavascript(Js.HAS_PASSWORD_BOX) { r -> signInOnPhone.visibility = if (r == "true") VISIBLE else GONE }
            postDelayed(this, 3000)
        }
    }
    private val mirror = FrameLayout(ctx).apply { setBackgroundColor(Color.BLACK); visibility = GONE }
    private val mirrorHint = TextView(ctx)
    private val videos = VideosView(ctx).apply { visibility = GONE }
    private val media = MediaView(ctx).apply { visibility = GONE }
    private lateinit var sidebar: View
    // The sidebar's buttons that come and go (see updateSidebar). Declared before the init block that builds them.
    /** The second side button: Live TV, a streaming service or the last one watched (Settings). */
    private var sideTwo: ImageView? = null
    private var keyboardButton: View? = null
    /** Fill screen and Reload: web pages only. */
    private var webButtons: List<View> = emptyList()

    private var fsCallback: WebChromeClient.CustomViewCallback? = null
    private var desktop = false
    private var lastWidth = 0

    init {
        setBackgroundColor(BG)
        setupWeb(web)
        home.setBackgroundColor(BG)
        home.addView(homeContent, FrameLayout.LayoutParams(MATCH, WRAP))

        // Content sits to the right of the sidebar, which is always visible.
        fun content() = FrameLayout.LayoutParams(MATCH, MATCH).apply { leftMargin = dp(SIDEBAR_DP) }
        addView(web, content().apply { topMargin = dp(WEB_BAR_DP) })
        webBar.apply {
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(BG)
            setPadding(dp(16), 0, dp(16), 0)
            addView(webBarTitle.apply { setTextColor(Look.DARK.muted); textSize = 15f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END },
                LinearLayout.LayoutParams(0, WRAP, 1f))
            // On a sign-in form: do it on the phone instead, where the password manager can fill it in.
            addView(signInOnPhone.apply {
                text = tr("Sign in on your phone"); textSize = 15f; setTextColor(Look.DARK.bg); visibility = GONE
                background = rounded(0xFFF3F4F6.toInt(), dp(16).toFloat())
                setPadding(dp(16), dp(6), dp(16), dp(6))
                setOnClickListener { openSignInOnPhone() }
            }, LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = dp(10) })
            // Page size: smaller shows more of a site (its video controls), bigger is easier to read. Tap the number for automatic.
            addView(zoomButton("−", tr("Smaller page")) { stepPageZoom(bigger = false) }, LinearLayout.LayoutParams(dp(44), dp(40)).apply { leftMargin = dp(10) })
            addView(pageZoomLabel.apply {
                setTextColor(Look.DARK.muted); textSize = 14f; gravity = Gravity.CENTER
                contentDescription = tr("Automatic page size")
                setOnClickListener { setPageZoom(0) }
            }, LinearLayout.LayoutParams(dp(52), dp(40)))
            addView(zoomButton("+", tr("Bigger page")) { stepPageZoom(bigger = true) }, LinearLayout.LayoutParams(dp(44), dp(40)))
            // Space on the right is left empty on purpose: that's where Android Auto's button sits.
            addView(View(ctx), LinearLayout.LayoutParams(dp(90), 1))
        }
        addView(webBar, FrameLayout.LayoutParams(MATCH, dp(WEB_BAR_DP)).apply { leftMargin = dp(SIDEBAR_DP) })
        // The moving background sits between the web page and the see-through home screen, and is shown only
        // together with home: it used to stay up after leaving home and covered every web page.
        addView(ambient, content())
        addView(home, content())
        addView(tv, content())
        addView(fullscreen, content())
        buildMirror()
        addView(mirror, content())
        addView(videos, content())
        addView(media, content())
        sidebar = buildSidebar()
        addView(sidebar, FrameLayout.LayoutParams(dp(SIDEBAR_DP), MATCH, Gravity.START))
        // A playing channel fills the whole car screen: the sidebar steps aside (issue #11).
        tv.onPlayerMode = { m -> tvFull(m == 2 && tv.visibility == VISIBLE) }
        videos.onPlayerChanged = { updateSidebar() } // search belongs to the list, not the player
        updateSidebar()

        WatchStore.onChange = watchListener
    }

    // ---- page size: web pages are shrunk on short car screens, by the user's − and + or automatically (core.PageZoom) ----

    private fun zoomButton(sign: String, label: String, tap: () -> Unit) = TextView(context).apply {
        text = sign; textSize = 22f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        contentDescription = label
        setOnClickListener { tap() }
    }

    private fun pageZoomPercent(): Int = Prefs.sp(context).getInt("page_size", 0).takeIf { it > 0 }
        ?: app.wayside.core.PageZoom.auto((height - paddingTop - paddingBottom) / resources.displayMetrics.density - WEB_BAR_DP)

    private fun stepPageZoom(bigger: Boolean) = setPageZoom(app.wayside.core.PageZoom.step(pageZoomPercent(), bigger))

    /** [percent] 0 = automatic. */
    private fun setPageZoom(percent: Int) {
        Prefs.sp(context).edit().putInt("page_size", percent).apply()
        applyPageZoom()
    }

    private fun applyPageZoom() {
        val percent = pageZoomPercent()
        pageZoomLabel.text = "$percent%"
        web.zoom = if (webFull) 1f else percent / 100f // a filled video has the screen to itself: no need to scale it
    }

    private fun setupWeb(w: WebView) {
        WebSetup.configure(w, context.applicationContext)
        w.addJavascriptInterface(CarKeys, "WaysideCarKeys") // tapping a text box opens the car keyboard
        w.webViewClient = CarHubWebClient(::webGone, ::pageLoaded)
        w.webChromeClient = CarHubChromeClient(context.applicationContext, ::showFullscreen, ::hideFullscreen)
        w.setBackgroundColor(Color.BLACK)
    }

    /** A page finished loading: ask once whether it zooms by itself (a map), for the car's pinch. */
    private fun pageLoaded(w: WebView) {
        if (w === web && !withToolbar) w.evaluateJavascript(Js.OWNS_PINCH) { r -> pageOwnsPinch = r == "true" }
    }

    /**
     * Android ended the web engine (usually low memory on the phone). Before, Wayside closed with it. Now a fresh
     * page takes the old one's place and opens the same address again, with a short note on the car screen.
     */
    private fun webGone(url: String?) {
        webFill(false) // the new page starts in its usual place; a filled video can be filled again
        exitFullscreen()
        pageOwnsPinch = false
        val n = PageWebView(context)
        setupWeb(n)
        WebSetup.setDesktop(n, desktop)
        n.visibility = if (home.visibility == VISIBLE) GONE else VISIBLE
        web = n
        applyPageZoom()
        addView(n, 0, FrameLayout.LayoutParams(MATCH, MATCH).apply { leftMargin = dp(SIDEBAR_DP); topMargin = dp(WEB_BAR_DP) })
        if (url != null && url != "about:blank") {
            WebSetup.load(n, url)
            if (home.visibility != VISIBLE) android.widget.Toast.makeText(context, tr("The page was reloaded: the phone ran low on memory."), android.widget.Toast.LENGTH_LONG).show()
        }
    }

    // ---------- night mode (see Night) ----------

    private var night: Boolean? = null

    /**
     * After dark: Wayside's own screens (home, sidebar) get darker, softer colours, so they don't glare.
     * Videos, Live TV and websites keep their picture.
     */
    fun setNight(on: Boolean) {
        if (night == on) return
        night = on
        val paint = if (on) android.graphics.Paint().apply {
            colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply {
                setSaturation(0.8f)
                postConcat(android.graphics.ColorMatrix().apply { setScale(0.68f, 0.66f, 0.62f, 1f) }) // dimmer, a touch warmer
            })
        } else null
        listOf(home, sidebar, webBar, ambient).forEach { v ->
            v.setLayerType(if (on) LAYER_TYPE_HARDWARE else LAYER_TYPE_NONE, paint)
        }
        if (home.visibility == VISIBLE) rebuildHome() // the home screen's day or night look
    }

    /** The car session is over for good: free every page and player it used (a new session builds new ones). */
    fun destroy() {
        exitFullscreen()
        stopTimers()
        WebViews.dispose(web)
    }

    private fun stopTimers() {
        removeCallbacks(signInWatch)
        removeCallbacks(garageReset)
        CarMedia.listeners.remove(nowListener)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != lastWidth) { lastWidth = w; post { rebuildHome() } }
        post { applyPageZoom() }
    }

    // ---------- knob navigation (see CarFocus) ----------

    val sidebarView: View get() = sidebar
    /** Wayside's home screen (the emulator's screen-size test checks its tiles). */
    val homeView: View get() = home
    val sidebarUsable: Boolean get() = sidebar.visibility == VISIBLE
    /** The panel on top of everything, or null when the web page is what's showing. */
    fun focusPanel(): View? = listOf(media, videos, mirror, fullscreen, tv, home).firstOrNull { it.visibility == VISIBLE }
    /** The page is open as the computer version of the site. */
    val webDesktop: Boolean get() = desktop
    /** True when the web page is what's on screen (the highlight then moves inside the page). */
    val webFront: Boolean get() = focusPanel() == null && web.visibility == VISIBLE && web.url != null

    // ---------- navigation ----------

    fun open(url: String, desktopMode: Boolean) {
        if (sectionOff("x:streaming") && Sites.forUrl(context, url) != null) { showHome(); return } // Streaming turned off in Sections
        lastOwn = null // something new takes over the players
        switchTo(Screen.WEB)
        pageOwnsPinch = false
        desktop = Sites.desktopFor(url, desktopMode)
        webBarTitle.text = Sites.forUrl(context, url)?.name ?: Site.baseHost(url)
        WebSetup.setDesktop(web, desktop)
        WebSetup.load(web, url)
        showWeb()
    }

    fun open(site: Site) = open(site.url, site.desktop)

    /** Live TV section. Pauses any web video so the two don't play at once. */
    fun showTv() {
        if (sectionOff("b:tv")) { showHome(); return } // turned off in Sections
        lastOwn = null // something new takes over the players
        switchTo(Screen.TV)
        tv.visibility = VISIBLE
        tv.render()
        tvFull(tv.isPlayerFull)
        updateSidebar()
    }

    /**
     * Something picked on the phone's launchpad. Checked here, when it runs (not when it was tapped).
     * Returns null when done, or a short reason to show on the phone.
     */
    fun openFromPhone(key: String): String? {
        val c = context
        if (key != "home" && !Tiles.on(c, key)) return tr("Turned off in Sections")
        when {
            key == "home" -> showHome()
            key == "b:tv" -> showTv()
            key.startsWith("s:") -> open(Sites.load(c).firstOrNull { it.url == key.removePrefix("s:") } ?: return tr("Not found"))
            key == "b:media" -> showMedia()
            key == "b:web" -> open("https://www.google.com", false)
            key == "b:videos" -> showVideos()
            key == "b:remoteplay" -> showMirror()
            key.startsWith("a:") -> showMirror(key.removePrefix("a:"))
            else -> return tr("Not found")
        }
        return null
    }

    /** A "Continue watching" item picked on the phone. */
    fun openUrlFromPhone(url: String, desktop: Boolean): String? {
        if (!Tiles.on(context, "x:streaming") || !Tiles.on(context, "x:continue")) return tr("Turned off in Sections")
        open(url, desktop); return null
    }

    fun showHome() {
        switchTo(Screen.HOME) // no Live TV running unseen behind the home screen
        rebuildHome()
        home.visibility = VISIBLE // the page keeps playing underneath
        syncAmbient()
        updateSidebar()
        updateHomeNow()
    }

    /**
     * Before another screen comes to the front: ends any full screen, closes the screens left behind and, for one
     * of Wayside's own players, pauses the web page (home keeps it playing underneath).
     */
    private fun switchTo(to: Screen) {
        webFill(false)
        exitFullscreen()
        if (to != Screen.MIRROR) hideMirror()
        if (to != Screen.VIDEOS) hideVideos()
        if (to != Screen.MEDIA) hideMedia()
        if (to != Screen.TV) hideTv()
        screens.show(to)
        applyChrome()
        if (to != Screen.WEB && to != Screen.HOME) web.evaluateJavascript(Js.PAUSE_ALL, null)
        if (to != Screen.HOME) { home.visibility = GONE; ambient.visibility = GONE }
    }

    /** The sidebar, the web title bar and the full-screen buttons, as [screens] says. */
    private fun applyChrome() {
        sidebar.visibility = if (screens.sidebarShown) VISIBLE else GONE
        webBar.visibility = if (screens.webBarShown) VISIBLE else GONE
        if (screens.fillButtonsShown) {
            fillExit.visibility = VISIBLE; fillZoom.visibility = VISIBLE
            fillExit.bringToFront(); fillZoom.bringToFront()
        } else if (fillButtons.isInitialized()) { fillExit.visibility = GONE; fillZoom.visibility = GONE }
    }

    /** The moving background shows only together with the home screen (it would cover web pages otherwise). */
    private fun syncAmbient() {
        ambient.visibility = if (home.visibility == VISIBLE && AmbientView.isOn(context)) VISIBLE else GONE
    }

    /**
     * Leaves a page's full-screen video and tells the page, so the video is back in its place when you return.
     * (Only hiding it left the page "stuck" in full screen: coming back showed a black video.)
     */
    private fun exitFullscreen() {
        val cb = fsCallback
        hideFullscreen()
        try { cb?.onCustomViewHidden() } catch (_: Exception) {}
    }

    /**
     * Opens this page on the phone (Wayside's sign-in browser, which shares its sign-ins with the car), so the phone's
     * password manager can fill it in. When it closes, the car's page reloads already signed in.
     */
    fun openSignInOnPhone() {
        if (withToolbar) return // never a browser on the car's own screen
        val url = web.url ?: return
        val i = android.content.Intent(context, PhoneWebActivity::class.java)
            .putExtra("url", url).putExtra("name", webBarTitle.text?.toString()).putExtra("desktop", desktop).putExtra("fromCar", true)
            
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        val opts = android.app.ActivityOptions.makeBasic().setLaunchDisplayId(android.view.Display.DEFAULT_DISPLAY).toBundle()
        // Android may not let an app open a page on the phone from the car screen (or the phone is locked): say where to find it.
        try { context.applicationContext.startActivity(i, opts) } catch (_: Exception) {}
        android.widget.Toast.makeText(context, tr("Look at your phone and unlock it. Nothing there? Open Wayside on the phone and tap Sign in next to this service."), android.widget.Toast.LENGTH_LONG).show()
    }

    /** Back from signing in on the phone: the page picks up the new sign-in. */
    fun reloadAfterPhoneSignIn() { if (web.url != null) web.reload() }

    private fun showWeb() {
        screens.show(Screen.WEB)
        home.visibility = GONE
        ambient.visibility = GONE
        web.visibility = VISIBLE
        updateSidebar()
    }

    fun back() {
        if (webFull) { webFill(false); return }
        if (videos.visibility == VISIBLE) { if (!videos.back()) showHome(); return }
        if (media.visibility == VISIBLE) { if (!media.back()) showHome(); return }
        if (mirror.visibility == VISIBLE) { showHome(); return }
        if (tv.visibility == VISIBLE) { if (!tv.back()) showHome(); return }
        when {
            fullscreen.visibility == VISIBLE -> { fsCallback?.onCustomViewHidden(); hideFullscreen() }
            home.visibility == VISIBLE -> if (pageBehindHome()) showWeb() else nothingBack()
            web.canGoBack() -> web.goBack()
            else -> showHome()
        }
    }

    private fun pageBehindHome() = web.url != null && !streamingPageOff()

    /**
     * Back on Wayside's home with nothing behind it: say so, instead of a button that seems not to work (testers kept
     * pressing it and thought the car screen had stopped answering, after closing a TV channel).
     */
    private var nothingBackAt = 0L
    private fun nothingBack() {
        CarLog.add(context, "back on home: nothing behind")
        val now = android.os.SystemClock.uptimeMillis()
        if (now - nothingBackAt < 4000) return
        nothingBackAt = now
        android.widget.Toast.makeText(context, tr("You're on Wayside's home: there's nothing to go back to."), android.widget.Toast.LENGTH_SHORT).show()
    }

    /** Whether [back] has somewhere to go: at home, only back to the page behind it. */
    fun hasBack(): Boolean = screens.hasBack(pageBehindHome())

    /** Back from the car's controls. Returns false when there's nothing to go back to (so the app can close). */
    fun handleBack(): Boolean {
        if (!hasBack()) return false
        back()
        return true
    }

    // ---------- sidebar: Home and Back always; every other button only where it does something ----------

    fun refreshSideButton() { sideTwo?.setImageResource(SideButton.icon(context)); updateSidebar() }

    /** Emulator screen-size test only: every button at once, the tallest the sidebar can get. */
    internal var testAllSideButtons = false
        set(v) { field = v; updateSidebar() }

    /** Shows the sidebar buttons that do something on the screen in front. Call after every change of screen. */
    private fun updateSidebar() {
        val c = context
        val panel = focusPanel() // null: a web page
        // What the home already offers as tiles needs no second button there.
        val homeKeys = if (panel === home) Tiles.visible(c).map { it.key } else emptyList()
        fun show(v: View?, on: Boolean) { v?.visibility = if (on || testAllSideButtons) VISIBLE else GONE }

        val side = SideButton.get(c)
        val tileOnHome = panel === home && when (side) {
            SideButton.TV -> "b:tv" in homeKeys
            SideButton.LAST -> homeKeys.any { it.startsWith("s:") }
            else -> Sites.load(c).any { SideButton.site(it.name) == side && "s:" + it.url in homeKeys }
        }
        val alreadyThere = side == SideButton.TV && (panel === tv || !Tiles.on(c, "b:tv"))
        show(sideTwo, !tileOnHome && !alreadyThere)

        // Typing: into a web page, a Live TV or video search, or (with the Web browser tile hidden) from the home.
        show(keyboardButton, panel == null || panel === tv || (panel === videos && !videos.playerShown) ||
            (panel === home && "b:web" !in homeKeys))
        webButtons.forEach { show(it, panel == null) }
    }

    /** Icon sidebar on the left, like Android Auto's own. Home and Back stay at the top, so they never move. */
    private fun buildSidebar(): View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setBackgroundColor(Look.DARK.bg)
        setPadding(0, dp(10), 0, dp(10))
        // On a short screen the buttons shrink to fit instead of being cut off at the bottom. Sized for all of
        // them, shown or not, so they don't change size from screen to screen.
        addOnLayoutChangeListener { v, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top == oldBottom - oldTop) return@addOnLayoutChangeListener
            val g = v as LinearLayout; val n = g.childCount.coerceAtLeast(1)
            val room = (bottom - top - dp(20)) / n
            val size = minOf(dp(56), room - dp(8)).coerceAtLeast(dp(36)); val gap = ((room - size) / 2).coerceIn(dp(2), dp(8))
            v.post { for (i in 0 until g.childCount) (g.getChildAt(i).layoutParams as LinearLayout.LayoutParams).let { lp ->
                if (lp.height != size || lp.topMargin != gap) { lp.width = size; lp.height = size; lp.topMargin = gap; lp.bottomMargin = gap; g.getChildAt(i).layoutParams = lp }
            } }
        }
        fun icon(res: Int, label: String, onClick: () -> Unit) = ImageView(context).apply {
            setImageResource(res)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = rounded(0xFF1A221F.toInt(), dp(16).toFloat())
            contentDescription = label
            setOnClickListener { onClick() }
        }
        fun add(v: View) = v.also { addView(it, LinearLayout.LayoutParams(dp(56), dp(56)).apply { topMargin = dp(8); bottomMargin = dp(8) }) }
        add(icon(R.drawable.ic_home, tr("Home")) { showHome() })
        add(icon(R.drawable.ic_back, tr("Back")) { back() })
        sideTwo = icon(SideButton.icon(context), tr("Second side button")) { SideButton.press(this@CarUi) }.also { add(it) }
        keyboardButton = add(icon(R.drawable.ic_keyboard, tr("Keyboard")) { CarController.openKeyboard?.invoke() })
        webButtons = listOf(
            add(icon(R.drawable.ic_fill, tr("Fill screen")) { toggleFill() }.apply { setOnLongClickListener { moveFill(); true } }),
            add(icon(R.drawable.ic_reload, tr("Reload")) { if (home.visibility != VISIBLE) web.reload() }),
        )
    }

    /**
     * Fill button: the page's video fills the WHOLE car screen — the sidebar and the page's title bar step aside
     * too, like a site's own full screen. A ✕ in the corner or the car's back button bring them back.
     */
    fun toggleFill() {
        if (screens.front != Screen.WEB) return
        if (webFull) { webFill(false); return }
        web.evaluateJavascript(Js.fillVideo("on", fillPos(), tr("Full video · hold the button to move it"))) { r -> if (r?.contains("on") == true) webFill(true) }
    }

    /** "Videos fill the screen" (Settings › Car screen, on by default): a programme starting to play fills the car screen. */
    fun autoFill() {
        if (webFull || home.visibility == VISIBLE || web.visibility != VISIBLE || fullscreen.visibility == VISIBLE) return
        if (!Prefs.sp(context).getBoolean("video_fill", true)) return
        web.evaluateJavascript(Js.fillVideo("on", fillPos(), "")) { r -> if (r?.contains("on") == true) webFill(true) }
    }

    private val webFull get() = screens.webFull
    /** The ✕ and fit buttons are made the first time a video fills the screen. */
    private val fillButtons = lazy { fillExit; fillZoom }
    private val fillExit by lazy {
        TextView(context).apply {
            text = "✕"; textSize = 18f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; alpha = 0.8f; visibility = GONE
            background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(0x99000000.toInt()) }
            contentDescription = tr("Exit full screen")
            setOnClickListener { webFill(false) }
        }.also { addView(it, FrameLayout.LayoutParams(dp(44), dp(44), Gravity.TOP or Gravity.START).apply { leftMargin = dp(10); topMargin = dp(10) }) }
    }

    /**
     * Next to the ✕ while a video fills the screen: zoom in until the picture covers the whole car screen (the edges
     * are cut), or back to the whole picture with bars. For videos shaped unlike the car screen (#44); the choice
     * is kept for the next videos, and the car's own back button still ends full screen as before.
     */
    private val fillZoom by lazy {
        android.widget.ImageView(context).apply {
            setImageResource(R.drawable.ic_fill); setPadding(dp(10), dp(10), dp(10), dp(10)); alpha = 0.8f; visibility = GONE
            background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(0x99000000.toInt()) }
            contentDescription = tr("How the video fits the screen")
            setOnClickListener { nextFit() }
        }.also { addView(it, FrameLayout.LayoutParams(dp(44), dp(44), Gravity.TOP or Gravity.START).apply { leftMargin = dp(62); topMargin = dp(10) }) }
    }

    private fun webFill(on: Boolean) {
        // A page's late answer must not fill the screen once another screen is in front.
        if (on == webFull || (on && screens.front != Screen.WEB)) return
        screens.webFull = on
        applyPageZoom()
        if (!on) web.evaluateJavascript(Js.fillVideo("off", fillPos(), ""), null)
        (web.layoutParams as? FrameLayout.LayoutParams)?.let { it.leftMargin = if (on) 0 else dp(SIDEBAR_DP); it.topMargin = if (on) 0 else dp(WEB_BAR_DP); it.rightMargin = 0; it.bottomMargin = 0; web.layoutParams = it }
        if (on) fillButtons.value
        applyChrome()
        if (on) applyFit(fitMode(), label = false)
    }

    // ---- 5.0: how the full-screen video fits, chosen per site: Fit (whole picture), Fill (edges cut), Stretch ----

    private fun fitHost(): String = try { android.net.Uri.parse(web.url ?: "").host?.removePrefix("www.") ?: "" } catch (_: Exception) { "" }

    private fun fitMode(): String {
        val sp = Prefs.sp(context)
        return sp.getString("video_fit:" + fitHost(), null)
            ?: if (sp.getBoolean("fill_zoom", false)) "fill" else "fit" // 4.x's one zoom switch, for every site
    }

    /** Applies [mode] to the page's video (the site's own full screen and Wayside's fill) and shows its name. */
    private fun applyFit(mode: String, label: Boolean) {
        fillZoom.setColorFilter(if (mode == "fit") Color.WHITE else Look.DARK.accent)
        val name = when (mode) { "fill" -> tr("Fill · edges cut"); "stretch" -> tr("Stretch"); else -> tr("Fit · whole picture") }
        web.evaluateJavascript(Js.videoFit(mode, if (label) name else ""), null)
    }

    /** Fit → Fill → Stretch → Fit, remembered for this site. */
    private fun nextFit() {
        val next = when (fitMode()) { "fit" -> "fill"; "fill" -> "stretch"; else -> "fit" }
        Prefs.sp(context).edit().putString("video_fit:" + fitHost(), next).apply()
        applyFit(next, label = true)
    }

    private fun fitButton() = android.widget.ImageView(context).apply {
        setImageResource(R.drawable.ic_fill); setPadding(dp(10), dp(10), dp(10), dp(10)); alpha = 0.8f
        background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(0x99000000.toInt()) }
        contentDescription = tr("How the video fits the screen")
        setColorFilter(if (fitMode() == "fit") Color.WHITE else Look.DARK.accent)
        setOnClickListener { nextFit(); setColorFilter(if (fitMode() == "fit") Color.WHITE else Look.DARK.accent) }
    }

    /** Hold the fill button: the filled video moves centre → left → right (for a passenger in the back). */
    fun moveFill() {
        if (home.visibility == VISIBLE) return
        val next = when (fillPos()) { "center" -> "left"; "left" -> "right"; else -> "center" }
        Prefs.sp(context).edit().putString("fill_pos", next).apply()
        val label = when (next) { "left" -> tr("Video on the left"); "right" -> tr("Video on the right"); else -> tr("Video in the centre") }
        web.evaluateJavascript(Js.fillVideo("move", next, label), null)
    }

    /** The audio delay setting changed on the phone: apply it to the page playing now, without reloading. */
    fun applyAudioDelay(ms: Int) { web.evaluateJavascript(Js.audioDelay(ms), null) }

    private fun fillPos() = Prefs.sp(context).getString("fill_pos", "center") ?: "center"

    /** Where a car swipe should start on the current screen, or null for "where the last tap was". */
    fun scrollTarget(lastX: Float, lastY: Float): android.graphics.PointF? {
        // Phone videos and My media: the middle. Elsewhere (home, web pages, Live TV): where you last tapped, so
        // rows that scroll sideways still work, unless that was the sidebar, whose buttons don't scroll.
        // Where the sidebar really is: Settings › Car screen margins and Android Auto's own panels move everything
        // (padding on this view). Using a fixed 0..76 dp here sent swipes that began after a tap on the sidebar to the
        // sidebar's buttons when a margin was set, so a slightly moving finger on ← cancelled it (4.1.0-beta3 diary).
        val sideR = paddingLeft + if (sidebar.visibility == VISIBLE) sidebar.width else 0
        val centre = android.graphics.PointF((sideR + width - paddingRight) / 2f, (paddingTop + height - paddingBottom) / 2f)
        if (fullscreen.visibility == VISIBLE) return null
        if (videos.visibility == VISIBLE || media.visibility == VISIBLE) return centre
        return if (lastX < sideR) centre else null
    }

    fun typeText(text: String) {
        if (tv.visibility == VISIBLE) { tv.search(text.trim()); return }
        if (videos.visibility == VISIBLE) { videos.search(text); return }
        if (home.visibility == VISIBLE || web.url == null) { openTyped(text); return }
        web.evaluateJavascript(Js.typeInto(text)) { r -> if (r != "true") openTyped(text) }
    }

    private fun openTyped(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        val q = URLEncoder.encode(t, "UTF-8")
        when {
            t.startsWith("http://") || t.startsWith("https://") -> open(t, desktop)
            !t.contains(' ') && t.contains('.') -> open("https://$t", desktop)
            (web.url ?: "").contains("youtube.") && !streamingPageOff() -> open("https://m.youtube.com/results?search_query=$q", false)
            else -> open("https://www.google.com/search?q=$q", desktop)
        }
    }

    private fun pill(t: String, onClick: () -> Unit) = label(t, 14f, bold = true).apply {
        background = rounded(Look.DARK.card2, dp(16).toFloat())
        setPadding(dp(14), dp(7), dp(14), dp(7))
        setOnClickListener { onClick() }
    }

    // A site's own full screen (YouTube's ⛶ button…) really fills the car screen: the sidebar steps aside and
    // a small button in the corner brings it back (the car's back button does too).
    private fun showFullscreen(view: View, cb: WebChromeClient.CustomViewCallback) {
        fullscreen.removeAllViews()
        fullscreen.addView(view, FrameLayout.LayoutParams(MATCH, MATCH))
        fullscreen.addView(TextView(context).apply {
            text = "✕"; textSize = 18f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; alpha = 0.8f
            background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(0x99000000.toInt()) }
            contentDescription = tr("Exit full screen")
            setOnClickListener { fsCallback?.onCustomViewHidden(); hideFullscreen() }
        }, FrameLayout.LayoutParams(dp(44), dp(44), Gravity.TOP or Gravity.START).apply { leftMargin = dp(10); topMargin = dp(10) })
        (fullscreen.layoutParams as? FrameLayout.LayoutParams)?.let { it.leftMargin = 0; fullscreen.layoutParams = it }
        screens.pageFull = true
        applyChrome()
        fullscreen.visibility = VISIBLE
        fsCallback = cb
        fullscreen.addView(fitButton(), FrameLayout.LayoutParams(dp(44), dp(44), Gravity.TOP or Gravity.START).apply { leftMargin = dp(62); topMargin = dp(10) })
        applyFit(fitMode(), label = false)
    }

    /** Leave Live TV: close its stream and bring the sidebar back if a channel had it hidden. */
    private fun hideTv() {
        tv.leave(); tv.visibility = GONE
        tvFull(false)
    }

    // Live TV playing in the car: the channel fills the car screen like a site's full screen does. The player's
    // own close button and the car's back button stop it, and the sidebar comes back.
    private var tvWide = false
    private fun tvFull(on: Boolean) {
        screens.tvFull = on
        if (on != tvWide) {
            tvWide = on
            (tv.layoutParams as? FrameLayout.LayoutParams)?.let { it.leftMargin = if (on) 0 else dp(SIDEBAR_DP); it.topMargin = 0; it.rightMargin = 0; it.bottomMargin = 0; tv.layoutParams = it }
        }
        applyChrome()
    }

    private fun hideFullscreen() {
        fullscreen.removeAllViews()
        fullscreen.visibility = GONE
        (fullscreen.layoutParams as? FrameLayout.LayoutParams)?.let { it.leftMargin = dp(SIDEBAR_DP); it.topMargin = 0; it.rightMargin = 0; it.bottomMargin = 0; fullscreen.layoutParams = it }
        screens.pageFull = false
        if (::sidebar.isInitialized) applyChrome()
        fsCallback = null
    }

    // ---- Pictures for the guides (CarSelfTestActivity, emulator only): a screen set up without touching settings ----
    /** "home" or "home-full": sets this car screen up for a picture; nothing is saved. */
    internal fun testScene(scene: String) {
        when (scene) {
            // Emulator only (CarSelfTestActivity checks): a home with something in it.
            "home-full" -> {
                Sites.save(context, listOf(Sites.newSite(context, "YouTube", "https://m.youtube.com", false), Sites.newSite(context, "Netflix", "https://www.netflix.com", true),
                    Sites.newSite(context, "Maps", "https://maps.example.com", false).copy(discreet = true)))
                GarageButton.save(context, "https://home.example.com/api/webhook/test", "Garage", true)
                WatchStore.report(context, "https://m.youtube.com/watch?v=a", "A video about trains", "", "https://example.com/none.jpg", 300, 900)
                WatchStore.report(context, "https://www.netflix.com/watch/1", "A series with a rather long name", "", "https://example.com/none.jpg", 2000, 2600)
                refreshGarage(); showHome()
            }
            else -> showHome()
        }
    }

    // ---------- the Home Assistant button (GarageButton): on the home's header ----------

    private val garageReset = Runnable { setGarage(GarageButton.State.READY) }

    private fun setGarage(s: GarageButton.State, backAfterMs: Long = 0) {
        removeCallbacks(garageReset)
        garage = s
        refreshGarageBox()
        if (backAfterMs > 0) postDelayed(garageReset, backAfterMs)
    }

    private fun refreshGarageBox() {
        val box = garageBox ?: return
        box.removeAllViews()
        if (GarageButton.isSet(context)) box.addView(garageView())
    }

    private fun tapGarage() {
        when (garage) {
            GarageButton.State.SENDING, GarageButton.State.SENT -> return // one press at a time: a second would stop or reverse the door
            GarageButton.State.READY, GarageButton.State.FAILED -> if (GarageButton.confirm(context)) { setGarage(GarageButton.State.ARMED, 4000); return }
            GarageButton.State.ARMED -> {}
        }
        setGarage(GarageButton.State.SENDING)
        GarageButton.press(context) { ok -> setGarage(if (ok) GarageButton.State.SENT else GarageButton.State.FAILED, 4000) }
    }

    /** The button was added, changed or removed on the phone. */
    fun refreshGarage() { setGarage(GarageButton.State.READY); if (home.visibility == VISIBLE) rebuildHome() }

    private fun garageView(): View = TextView(context).apply {
        val s = garage
        text = when (s) {
            GarageButton.State.ARMED -> tr("Tap again"); GarageButton.State.SENDING -> tr("Sending")
            GarageButton.State.SENT -> tr("Sent"); GarageButton.State.FAILED -> tr("No answer"); else -> GarageButton.name(context)
        }
        val bg = when (s) { GarageButton.State.ARMED -> Look.DARK.accent; GarageButton.State.SENT -> 0xFF3DD68C.toInt(); GarageButton.State.FAILED -> 0xFFFF5252.toInt(); else -> Look.DARK.line }
        val ink = if (s == GarageButton.State.READY || s == GarageButton.State.SENDING) Color.WHITE else Look.DARK.bg
        textSize = 15f; setTextColor(ink); gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; maxWidth = dp(180)
        typeface = Fonts.bold
        val ic = context.getDrawable(R.drawable.ic_garage)?.mutate()?.apply { setTint(ink); setBounds(0, 0, dp(18), dp(18)) }
        setCompoundDrawables(ic, null, null, null); compoundDrawablePadding = dp(8)
        setPadding(dp(14), dp(10), dp(14), dp(10))
        background = rounded(bg, dp(15).toFloat())
        contentDescription = GarageButton.name(context)
        setOnClickListener { tapGarage() }
    }

    // ---------- car media buttons (steering wheel) and the players' Play/Pause ----------

    /**
     * Play/pause what's on screen. [wantPlaying] null = toggle. [unseen]: the car's own media buttons, which must
     * not start a web page that isn't in front.
     */
    fun mediaPlayPause(wantPlaying: Boolean?, unseen: Boolean = false) {
        when {
            lastOwn == "videos" && !videos.isPlaying && !media.isPlaying && videos.nowInfo != null -> if (wantPlaying == null) videos.playPause() else videos.setPlaying(wantPlaying)
            lastOwn == "media" && !videos.isPlaying && !media.isPlaying && media.nowInfo != null -> if (wantPlaying == null) media.playPause() else media.setPlaying(wantPlaying)
            videos.visibility == VISIBLE || videos.isPlaying -> if (wantPlaying == null) videos.playPause() else videos.setPlaying(wantPlaying)
            media.visibility == VISIBLE || media.isPlaying -> if (wantPlaying == null) media.playPause() else media.setPlaying(wantPlaying)
            tv.visibility == VISIBLE && tv.isPlaying -> if (wantPlaying == null) tv.playPause() else tv.setPlaying(wantPlaying)
            streamingPageOff() -> web.evaluateJavascript(Js.PAUSE_ALL, null) // Streaming turned off: its page stays paused
            wantPlaying == false -> web.evaluateJavascript(Js.PAUSE_ALL, null)
            unseen && screens.front != Screen.WEB -> if (wantPlaying == null) ifPagePlaying { web.evaluateJavascript(Js.PAUSE_ALL, null) }
            else -> web.evaluateJavascript(if (wantPlaying == true) Js.PLAY else Js.PLAY_PAUSE, null)
        }
    }

    private fun ifPagePlaying(then: () -> Unit) = web.evaluateJavascript(Js.IS_PLAYING) { r -> if (r == "true") then() }

    /** Next / previous: 30 s forward or 10 s back in a video; the next or previous channel on Live TV. */
    fun mediaSkip(forward: Boolean, unseen: Boolean = false) {
        when {
            lastOwn == "videos" && !videos.isPlaying && !media.isPlaying && videos.nowInfo != null -> videos.seekBy(if (forward) 30_000 else -10_000)
            lastOwn == "media" && !videos.isPlaying && !media.isPlaying && media.nowInfo != null -> media.seekBy(if (forward) 30_000 else -10_000)
            videos.visibility == VISIBLE || videos.isPlaying -> videos.seekBy(if (forward) 30_000 else -10_000)
            media.visibility == VISIBLE || media.isPlaying -> media.seekBy(if (forward) 30_000 else -10_000)
            tv.visibility == VISIBLE -> tv.stepChannel(if (forward) 1 else -1) // Live TV: next / previous channel
            streamingPageOff() -> {}
            unseen && screens.front != Screen.WEB -> ifPagePlaying { skipPage(forward) }
            else -> skipPage(forward)
        }
    }

    private fun skipPage(forward: Boolean) {
        val seek = Js.seekBy(if (forward) 30 else -10)
        if (Prefs.sp(context).getString("skip_mode", "seek") == "next")
            web.evaluateJavascript(Js.nextVideo(forward)) { r -> if (r != "true") web.evaluateJavascript(seek, null) }
        else web.evaluateJavascript(seek, null)
    }

    /**
     * What's playing on Wayside's car screen, for the car's media buttons and displays (media card, and the
     * instrument cluster on cars that show media there): title, second line, picture, progress.
     */
    fun nowInfo(cb: (NowInfo) -> Unit) {
        when {
            videos.isPlaying -> { lastOwn = "videos"; cb(videos.nowInfo ?: NowInfo(true, videos.title)) }
            media.isPlaying -> { lastOwn = "media"; cb(media.nowInfo ?: NowInfo(true, media.title)) }
            tv.visibility == VISIBLE && tv.isPlaying -> { lastOwn = "tv"; cb(tv.nowInfo ?: NowInfo(false, tr("Live TV"))) }
            // Paused, but it was the last of Wayside's own to play: it stays the one to start again.
            lastOwn == "videos" && videos.nowInfo != null -> cb(videos.nowInfo!!)
            lastOwn == "media" && media.nowInfo != null -> cb(media.nowInfo!!)
            web.url == null || streamingPageOff() -> cb(NowInfo.NONE) // a service's page left paused with Streaming off isn't "playing"
            else -> {
                val site = webBarTitle.text?.toString().orEmpty()
                web.evaluateJavascript(Js.NOW_INFO) { r ->
                    val o = try { org.json.JSONArray("[$r]").optString(0, null)?.takeIf { it.startsWith("{") }?.let { org.json.JSONObject(it) } } catch (_: Exception) { null }
                    // A page with nothing to play (a menu, a sign-in page) isn't a sound to control.
                    if (o == null) { cb(NowInfo.NONE); return@evaluateJavascript }
                    if (o.optBoolean("p")) lastOwn = "web"
                    // A private site plays without its titles or pictures on the car's displays.
                    if (web.url?.let { Sites.forUrl(context, it) }?.discreet == true) { cb(NowInfo(o.optBoolean("p"), "Wayside")); return@evaluateJavascript }
                    val artist = o.optString("a")
                    cb(NowInfo(
                        playing = o.optBoolean("p"),
                        title = o.optString("t").ifBlank { web.title.orEmpty() },
                        subtitle = if (artist.isNotBlank() && artist != site) "$artist · $site" else site,
                        art = o.optString("img").takeIf { it.startsWith("https://") || it.startsWith("http://") },
                        positionMs = (o.optDouble("c", 0.0) * 1000).toLong().coerceAtLeast(0),
                        durationMs = (o.optDouble("d", 0.0) * 1000).toLong().coerceIn(0, 48 * 3600_000L),
                    ))
                }
            }
        }
    }

    // ---------- Simple controls (cars without a touchscreen): the car's own buttons ----------

    /** Plays a Live TV channel picked in the car's list; [keys] is that list, for previous / next. */
    fun simplePlayTv(key: String, keys: List<String>) {
        val ch = app.wayside.tv.TvRepo.find(key) ?: return
        showTv()
        if (tv.visibility != VISIBLE) return // no sound behind a hidden player
        tv.playFrom(ch, keys.mapNotNull { app.wayside.tv.TvRepo.find(it) })
    }

    fun simpleStepTv(delta: Int) { if (tv.visibility == VISIBLE) tv.stepChannel(delta) }

    /** Plays a phone video picked in the car's list. */
    fun simplePlayVideo(id: Long) { showVideos(); if (videos.visibility == VISIBLE) videos.playById(id) }

    /** Jumps in whatever is playing (negative = back). */
    fun simpleSeek(seconds: Int) {
        when {
            videos.visibility == VISIBLE || videos.isPlaying -> videos.seekBy(seconds * 1000L)
            media.visibility == VISIBLE || media.isPlaying -> media.seekBy(seconds * 1000L)
            tv.visibility == VISIBLE -> {}
            else -> web.evaluateJavascript(Js.seekBy(seconds), null)
        }
    }

    /** Close any Live TV stream (the car screen is going away). */
    fun leaveTv() = tv.leave()

    // ---------- home screen ----------

    fun rebuildHome() {
        val c = context
        // See-through home screen when the moving background is on.
        val moving = AmbientView.isOn(c)
        syncAmbient()
        // White frosted glass by day, smoked glass at night (the car's own day/night when it tells it); plain dark
        // over the moving background and the search results.
        val hp = if (moving) Look.DARK else Look.car(c)
        homeP = hp
        if (moving) home.setBackgroundColor(Color.TRANSPARENT)
        else if (hp.glass) { if ((home.background as? GlassBackground)?.isNight != hp.dark) home.background = GlassBackground(hp.dark) }
        else home.setBackgroundColor(hp.bg)
        homeContent.removeAllViews()
        homeContent.setPadding(dp(10), dp(6), dp(10), dp(12))

        // One compact header: name, the garage button, clock. The space on the right stays empty for Android
        // Auto's own button, as on web pages.
        homeContent.addView(LinearLayout(c).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), 0, dp(76), 0)
            addView(label(tr("Wayside"), 20f, bold = true, color = hp.text).apply { maxLines = 1; Look.brand(this, 22) }, LinearLayout.LayoutParams(0, WRAP, 1f))
            garageBox = FrameLayout(c).also { addView(it, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(14) }) }
            refreshGarageBox()
            addView(TextClock(c).apply { format24Hour = "HH:mm"; format12Hour = "h:mm"; textSize = 20f; setTextColor(hp.text); typeface = Fonts.bold })
        }, LinearLayout.LayoutParams(MATCH, dp(44)))

        // A new version is out: a short note (installing happens on the phone)
        Updates.check(c) { if (home.visibility == VISIBLE) rebuildHome() }
        Updates.available(c)?.let { up ->
            homeContent.addView(LinearLayout(c).apply {
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(0xCC1E6B3A.toInt(), dp(12).toFloat())
                setPadding(dp(14), dp(6), dp(14), dp(6))
                addView(ImageView(c).apply { setImageResource(app.wayside.R.drawable.ms_update) }, LinearLayout.LayoutParams(dp(22), dp(22)).apply { rightMargin = dp(10) })
                addView(label(tr("Wayside %1\$s is out · open Wayside on your phone to update", up.version), 14f), LinearLayout.LayoutParams(0, WRAP, 1f))
            }, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(4); bottomMargin = dp(4); leftMargin = dp(4); rightMargin = dp(4) })
        }

        // Big tiles first, in the order chosen on the phone: smaller on short screens so more of them fit.
        val d = resources.displayMetrics.density
        val short = (height - paddingTop - paddingBottom) / d < 520
        val room = (home.width.takeIf { it > 0 } ?: (width - paddingLeft - paddingRight - dp(SIDEBAR_DP))) - dp(20)
        val cols = (room / dp(if (short) 120 else 168)).coerceIn(2, 8)
        val tileH = dp(if (short) 94 else 136)
        val grid = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        Tiles.visible(c).map { homeTile(it, hp, short) }.chunked(cols).forEach { chunk ->
            val r = LinearLayout(c)
            fun lp() = LinearLayout.LayoutParams(0, tileH, 1f).apply { setMargins(dp(4), dp(3), dp(4), dp(3)) }
            chunk.forEach { t -> r.addView(t, lp()) }
            repeat(cols - chunk.size) { r.addView(View(c), lp()) }
            grid.addView(r)
        }
        homeContent.addView(grid, LinearLayout.LayoutParams(MATCH, WRAP))

        // What's playing, with its buttons: only while there is something to control.
        homeNowBox = homeNowCard(hp).apply { visibility = GONE }
        homeContent.addView(homeNowBox, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8); leftMargin = dp(4); rightMargin = dp(4) })
        updateHomeNow()

        // Continue watching: your own servers and the streaming sites, in one row.
        val row = LinearLayout(c)
        if (Tiles.on(c, "x:continue")) {
            if (Tiles.on(c, "b:media")) {
                MediaResume.refresh(c) { if (home.visibility == VISIBLE) rebuildHome() }
                MediaResume.entries.forEach { e -> row.addView(mediaCard(e)) }
            }
            if (Tiles.on(c, "x:streaming")) WatchStore.all(c).forEach { row.addView(watchCard(it)) }
        }
        if (row.childCount > 0) {
            homeContent.addView(sectionTitle(tr("Continue watching")).apply { setPadding(dp(4), dp(10), 0, dp(6)) })
            homeContent.addView(HorizontalScrollView(c).apply { isHorizontalScrollBarEnabled = false; addView(row) })
        }
        updateSidebar() // tiles may have been added or hidden on the phone
    }

    private var homeNowBox: View? = null

    /** The look the home screen was last drawn with. */
    private var homeP: Look.Palette = Look.DARK

    private fun homeCardBg(p: Look.Palette) = GradientDrawable().apply {
        setColor(p.card); cornerRadius = dp(18).toFloat(); if (!p.dark || p.glass) setStroke(dp(1), p.line) // glass: its light edge
    }

    /** One big tile of the home screen: its icon and name; opens like the phone's launchpad does. */
    private fun homeTile(t: Tiles.Tile, p: Look.Palette, short: Boolean): View = LinearLayout(context).apply {
        val look = Look.tile(t.key, t.label)
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
        setPadding(dp(4), dp(4), dp(4), dp(4))
        background = homeCardBg(p)
        val circle = FrameLayout(context).apply { background = rounded(look.hue.bg(p), dp(if (short) 13 else 18).toFloat()); clipToOutline = true }
        val iv = ImageView(context).apply { setImageResource(look.icon); imageTintList = android.content.res.ColorStateList.valueOf(look.hue.fg(p)) }
        circle.addView(iv, FrameLayout.LayoutParams(dp(if (short) 26 else 34), dp(if (short) 26 else 34), Gravity.CENTER))
        if (t.key.startsWith("a:")) PhoneApps.info(context, t.key.removePrefix("a:"))?.icon?.let { iv.setImageDrawable(it); iv.imageTintList = null }
        // A site marked private keeps the plain icon.
        if (t.key.startsWith("s:")) Sites.load(context).firstOrNull { it.url == t.key.removePrefix("s:") }?.takeIf { !it.discreet }?.let { site ->
            Images.load(Sites.iconUrl(site), iv) { _ -> iv.post { iv.imageTintList = null } }
        }
        addView(circle, LinearLayout.LayoutParams(dp(if (short) 42 else 60), dp(if (short) 42 else 60)))
        addView(label(look.label, if (short) 14f else 18f, bold = true, color = p.text).apply {
            gravity = Gravity.CENTER; maxLines = if (short) 2 else 1; ellipsize = TextUtils.TruncateAt.END; setPadding(0, dp(if (short) 3 else 8), 0, 0)
        })
        contentDescription = look.label
        isFocusable = true
        setOnClickListener { openFromPhone(t.key)?.let { why -> android.widget.Toast.makeText(context, why, android.widget.Toast.LENGTH_SHORT).show() } }
    }

    private var homeNowTitle: TextView? = null
    private var homeNowSub: TextView? = null
    private var homeNowArt: ImageView? = null
    private var homeNowPlay: ImageView? = null
    private var homeNowArtUrl: String? = null
    private val nowListener: (NowInfo) -> Unit = { n -> if (home.visibility == VISIBLE) showHomeNow(n) }

    /** What's playing in Wayside, with previous / play-pause / next. */
    private fun homeNowCard(p: Look.Palette): View = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(14), dp(12), dp(14), dp(12))
        background = homeCardBg(p)
        val art = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP; background = rounded(p.card2, dp(12).toFloat()); clipToOutline = true }
        homeNowArt = art; homeNowArtUrl = null
        addView(art, LinearLayout.LayoutParams(dp(76), dp(76)).apply { rightMargin = dp(14) })
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            homeNowSrc = label("", 12f, bold = true, color = p.muted).apply { maxLines = 1 }
            addView(homeNowSrc)
            homeNowTitle = label("", 17f, bold = true, color = p.text).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
            homeNowSub = label("", 14f, color = p.muted).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
            addView(homeNowTitle); addView(homeNowSub)
        }, LinearLayout.LayoutParams(0, WRAP, 1f).apply { rightMargin = dp(8) })
        fun btn(res: Int, desc: String, bg: Int, fg: Int, act: () -> Unit) = ImageView(context).apply {
            setImageResource(res); imageTintList = android.content.res.ColorStateList.valueOf(fg)
            setPadding(dp(14), dp(14), dp(14), dp(14)); background = rounded(bg, dp(99).toFloat())
            contentDescription = desc; isFocusable = true
            setOnClickListener { act(); postDelayed({ updateHomeNow() }, 400) }
        }
        addView(btn(R.drawable.ms_prev, tr("Previous"), p.card2, p.text) { mediaSkip(false) }, LinearLayout.LayoutParams(dp(56), dp(56)))
        homeNowPlay = btn(R.drawable.ms_play, tr("Play/Pause"), p.accentStrong, Fonts.on(p.accentStrong)) { mediaPlayPause(null) }
        addView(homeNowPlay, LinearLayout.LayoutParams(dp(64), dp(64)).apply { leftMargin = dp(10); rightMargin = dp(10) })
        addView(btn(R.drawable.ms_next, tr("Next"), p.card2, p.text) { mediaSkip(true) }, LinearLayout.LayoutParams(dp(56), dp(56)))
    }

    private var homeNowSrc: TextView? = null

    /** Which of Wayside's own players played last ("videos", "media", "tv", "web"): a paused one stays in charge. */
    private var lastOwn: String? = null

    /** The car's own media buttons (steering wheel, Android Auto's media card) reach Wayside's session. */
    fun carKey(play: Boolean? = null, skip: Int = 0) { if (skip != 0) mediaSkip(skip > 0, unseen = true) else mediaPlayPause(play, unseen = true) }

    /** Shows what [CarMedia] last read, and asks it to read again now. */
    private fun updateHomeNow() {
        if (homeNowTitle == null) return
        CarMedia.current?.let(::showHomeNow)
        CarMedia.pollNow()
    }

    private fun showHomeNow(n: NowInfo) {
        val t = homeNowTitle ?: return
        homeNowBox?.visibility = if (n.title.isBlank()) GONE else VISIBLE
        homeNowSrc?.text = if (n.title.isBlank()) "" else "Wayside"
        t.text = n.title
        homeNowSub?.text = n.subtitle
        homeNowPlay?.setImageResource(if (n.playing) R.drawable.ms_pause else R.drawable.ms_play)
        if (n.art != homeNowArtUrl) { homeNowArtUrl = n.art; homeNowArt?.let { if (n.art != null) Images.load(n.art, it) else it.setImageDrawable(null) } }
    }

    /** One card of the Continue watching row: a wide picture, how far you got, and what it is. */
    private fun resumeCard(title: String, sub: String, progress: Float, badge: View?, picture: (ImageView) -> Unit, onOpen: () -> Unit): View {
        val c = context
        val w = dp(208); val h = dp(117)
        return LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(w, WRAP).apply { leftMargin = dp(6); rightMargin = dp(8) }
            val frame = FrameLayout(c).apply { background = rounded(homeP.card2, dp(14).toFloat()); clipToOutline = true }
            // The title shows behind the picture, in case there is none.
            frame.addView(label(title, 15f, bold = true).apply { gravity = Gravity.CENTER; maxLines = 3; ellipsize = TextUtils.TruncateAt.END; setPadding(dp(12), 0, dp(12), 0) }, FrameLayout.LayoutParams(MATCH, MATCH))
            frame.addView(ImageView(c).apply { scaleType = ImageView.ScaleType.CENTER_CROP; picture(this) }, FrameLayout.LayoutParams(MATCH, MATCH))
            if (progress > 0.02f) {
                frame.addView(View(c).apply { setBackgroundColor(0x66000000) }, FrameLayout.LayoutParams(MATCH, dp(5), Gravity.BOTTOM))
                frame.addView(View(c).apply { setBackgroundColor(homeP.accent) }, FrameLayout.LayoutParams((w * progress.coerceAtMost(1f)).toInt(), dp(5), Gravity.BOTTOM or Gravity.START))
            }
            if (badge != null) frame.addView(badge, FrameLayout.LayoutParams(dp(28), dp(28), Gravity.TOP or Gravity.END).apply { setMargins(0, dp(8), dp(8), 0) })
            addView(frame, LinearLayout.LayoutParams(w, h))
            addView(label(title, 15f, bold = true, color = homeP.text).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(dp(2), dp(6), 0, 0) })
            addView(label(sub.ifBlank { " " }, 13f, color = homeP.muted).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(dp(2), 0, 0, 0) })
            contentDescription = title
            isFocusable = true
            setOnClickListener { onOpen() }
        }
    }

    private fun watchCard(e: WatchEntry): View {
        val site = Sites.load(context).firstOrNull { it.name == e.platform }
        return resumeCard(e.title, e.platform, e.progress, site?.let { siteIcon(it, 28) }, { Images.load(e.poster, it) }) { open(e.resumeUrl, site?.desktop ?: true) }
    }

    private fun mediaCard(e: MediaResume.Entry): View {
        val m = e.item
        val episode = m.type == "Episode"
        return resumeCard(if (episode) m.seriesName ?: m.name else m.name, if (episode) m.sub.substringAfter(" · ", "").let { n -> if (n.isBlank()) m.name else "$n · ${m.name}" } else m.sub,
            if (m.runTicks > 0) m.posTicks.toFloat() / m.runTicks else 0f, null, { v ->
                val wide = MediaServers.wideImageUrl(e.server, m); val poster = MediaServers.imageUrl(e.server, m)
                v.tag = m.id
                if (wide == null) Images.load(poster, v)
                else Images.bitmap(wide) { b -> if (v.tag == m.id) { if (b != null) v.setImageBitmap(b) else Images.load(poster, v) } } // no backdrop: the poster
            }) { showMedia(); if (media.visibility == VISIBLE) media.playItem(e.server, m) }
    }

    /** A switch changed in Sections on the phone: the home shows it at once, and a part turned off closes. */
    fun refreshSections() {
        refreshSideButton()
        val open = listOf(tv to "b:tv", videos to "b:videos", media to "b:media", mirror to "b:remoteplay")
        // the web page stays loaded under the other screens: a service's page is "open" only when nothing covers it
        val pageOff = streamingPageOff()
        if (pageOff) web.evaluateJavascript(Js.PAUSE_ALL, null)
        val pageShown = pageOff && listOf(media, videos, mirror, tv, home).none { it.visibility == VISIBLE }
        if (sectionOff("b:videos")) videos.pause()
        if (sectionOff("b:media")) media.pause()
        // play/pause and the media card no longer pick up something whose section is off
        if ((lastOwn == "videos" && sectionOff("b:videos")) || (lastOwn == "media" && sectionOff("b:media"))) lastOwn = null
        val closing = open.any { (v, k) -> v.visibility == VISIBLE && sectionOff(k) } || pageShown
        if (closing) showHome() else if (home.visibility == VISIBLE) rebuildHome()
    }

    /** A streaming service's page is loaded while Streaming is turned off in Sections. */
    private fun streamingPageOff() = sectionOff("x:streaming") && web.url?.let { Sites.forUrl(context, it) != null } == true

    /** Is this part of Wayside turned off in Sections on the phone? */
    private fun sectionOff(key: String) = !Tiles.on(context, key)

    fun showVideos() {
        if (sectionOff("b:videos")) { showHome(); return } // turned off in Sections
        switchTo(Screen.VIDEOS)
        videos.visibility = VISIBLE
        videos.start()
        updateSidebar()
    }

    fun showMedia() {
        if (sectionOff("b:media")) { showHome(); return } // turned off in Sections
        switchTo(Screen.MEDIA)
        media.visibility = VISIBLE
        media.start()
        updateSidebar()
    }

    /** Leaving My media: video stops, music keeps playing until you pause it. */
    private fun hideMedia() {
        if (media.visibility != VISIBLE) return
        media.leave()
        media.visibility = GONE
    }

    private fun hideVideos() {
        videos.pause()
        if (videos.visibility != VISIBLE) return
        videos.visibility = GONE
    }

    private fun buildMirror() {
        val tex = android.view.TextureView(context)
        tex.surfaceTextureListener = object : android.view.TextureView.SurfaceTextureListener {
            var s: android.view.Surface? = null
            override fun onSurfaceTextureAvailable(st: android.graphics.SurfaceTexture, w: Int, h: Int) {
                s = android.view.Surface(st); Mirror.setSurface(s, w, h, resources.displayMetrics.densityDpi)
            }
            override fun onSurfaceTextureSizeChanged(st: android.graphics.SurfaceTexture, w: Int, h: Int) {
                Mirror.setSurface(s, w, h, resources.displayMetrics.densityDpi)
            }
            override fun onSurfaceTextureDestroyed(st: android.graphics.SurfaceTexture): Boolean {
                Mirror.setSurface(null, 0, 0, 0); s?.release(); s = null; return true
            }
            override fun onSurfaceTextureUpdated(st: android.graphics.SurfaceTexture) {}
        }
        mirror.addView(tex, FrameLayout.LayoutParams(MATCH, MATCH))
        mirrorHint.apply {
            setTextColor(Color.WHITE); textSize = 18f; gravity = Gravity.CENTER
            setPadding(dp(40), 0, dp(40), 0); setBackgroundColor(0xEE0B0F1A.toInt())
        }
        mirror.addView(mirrorHint, FrameLayout.LayoutParams(MATCH, MATCH))
        // The hint follows mirroring through mirrorListener, registered while this screen is attached.
    }

    private val mirrorListener: (Boolean) -> Unit = { updateMirrorHint() }

    override fun onDetachedFromWindow() {
        stopTimers()
        // A pending second tap or result note is forgotten with its timer.
        if (garage != GarageButton.State.SENDING) garage = GarageButton.State.READY
        Night.listeners.remove(nightListener)
        Mirror.listeners.remove(mirrorListener)
        // The car screen is closing (unplugged): nothing may keep playing or running unseen on the phone.
        try { web.evaluateJavascript(Js.PAUSE_ALL, null); web.onPause() } catch (_: Exception) {}
        try { tv.leave() } catch (_: Exception) {}
        hideMirror()
        if (WatchStore.onChange === watchListener) WatchStore.onChange = null
        // Free the players.
        videos.release()
        media.release()
        super.onDetachedFromWindow()
    }

    private val nightListener: () -> Unit = { post { night = null; setNight(Night.isNight(context)) } }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        Night.listeners.add(nightListener)
        removeCallbacks(signInWatch); postDelayed(signInWatch, 3000)
        if (nowListener !in CarMedia.listeners) CarMedia.listeners.add(nowListener)
        refreshGarageBox()
        if (mirrorListener !in Mirror.listeners) Mirror.listeners.add(mirrorListener)
        web.onResume()
        // A link shared from the phone before Wayside was on the car.
        CarController.pendingLink?.let { (u, d) -> CarController.pendingLink = null; post { open(u, d) } }
        // Simple controls: something picked in the car's menus before this screen existed.
        CarController.pendingUi?.let { a -> CarController.pendingUi = null; post { a(this) } }
    }

    private fun updateMirrorHint() {
        mirrorHint.setOnClickListener(null); mirrorHint.isClickable = false
        if (Mirror.isRunning && !Mirror.locked) { mirrorHint.visibility = GONE; return }
        mirrorHint.visibility = VISIBLE
        if (Mirror.isRunning) { mirrorHint.text = tr("Your phone is locked. Unlock it and the picture comes back here."); return }
        if (Mirror.failed && !Mirror.isRunning) {
            mirrorHint.text = tr("Screen sharing couldn't start on this phone.\n\nTap here to try again.")
            mirrorHint.setOnClickListener { Mirror.start(context.applicationContext, Mirror.lastApp) }
            return
        }
        if (Mirror.endedAt > 0 && System.currentTimeMillis() - Mirror.endedAt < 30 * 60_000L) {
            mirrorHint.text = tr("Screen sharing stopped (the phone locked).\n\nTap here to share it again, then tap \"Start\" on the phone.")
            mirrorHint.setOnClickListener { Mirror.start(context.applicationContext, Mirror.lastApp) }
            return
        }
        mirrorHint.text = tr("Look at your phone: tap \"Start\" to share the screen (one app or the entire screen).\n\n") +
            tr("Then open the app you want on the phone, for example a game-streaming app with a Bluetooth controller.\n\n") +
            tr("Nothing on the phone? Open Wayside on the phone and tap \"Phone screen on the car\".")
    }

    fun showMirror(openApp: String? = null) {
        if (sectionOff(if (openApp == null) "b:remoteplay" else "a:$openApp")) { showHome(); return } // turned off in Sections
        switchTo(Screen.MIRROR)
        mirror.visibility = VISIBLE
        updateSidebar()
        updateMirrorHint()
        if (!Mirror.isRunning) Mirror.start(context.applicationContext, openApp)
        else if (openApp != null && !PhoneApps.launch(context.applicationContext, openApp))
            android.widget.Toast.makeText(context, tr("Open %1\$s on your phone", PhoneApps.info(context, openApp)?.label ?: tr("the app")), android.widget.Toast.LENGTH_LONG).show()
    }

    private fun hideMirror() {
        if (mirror.visibility != VISIBLE) return
        mirror.visibility = GONE
        Mirror.stop()
    }

    /**
     * The service's own icon, fetched from its website the way a browser shows a bookmark icon.
     * Shows the coloured initials until (or if) the icon loads.
     */
    private fun siteIcon(s: Site, sizeDp: Int): View = FrameLayout(context).apply {
        background = rounded(Look.DARK.line, dp(8).toFloat())
        clipToOutline = true
        addView(TextView(context).apply {
            text = s.badge; textSize = (sizeDp / 4).toFloat(); gravity = Gravity.CENTER
            setTypeface(typeface, Typeface.BOLD); setTextColor(Color.WHITE)
        }, FrameLayout.LayoutParams(MATCH, MATCH))
        addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            Images.load(Sites.iconUrl(s), this)
        }, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    // ---------- helpers ----------

    private fun sectionTitle(t: String) = label(t, 18f, bold = true, color = homeP.text).apply {
        setPadding(dp(6), dp(18), 0, dp(6))
    }

    private fun label(t: String, size: Float, bold: Boolean = false, color: Int = Color.WHITE) = TextView(context).apply {
        text = t; textSize = size; setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun rounded(color: Int, radius: Float) = GradientDrawable().apply { setColor(color); cornerRadius = radius }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        private val BG = Look.DARK.bg
        private const val SIDEBAR_DP = 76
        private const val WEB_BAR_DP = 52
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
