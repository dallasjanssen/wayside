package app.wayside

import android.content.Intent
import androidx.activity.OnBackPressedCallback
import androidx.car.app.AppManager
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.ScreenManager
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.CarIcon
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.core.graphics.drawable.IconCompat
import app.wayside.tv.Epg
import app.wayside.tv.TvRepo
import androidx.car.app.Session
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.ItemList
import androidx.car.app.model.SearchTemplate
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

open class CarHubService : CarAppService() {
    // Personal sideloaded app: accept any Android Auto host.
    override fun createHostValidator(): HostValidator = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
    // While Android Auto has this service open, the cluster choice must not swap the car services (it would close it).
    override fun onCreate() { super.onCreate(); Cluster.bound++ }
    override fun onDestroy() {
        Cluster.bound = (Cluster.bound - 1).coerceAtLeast(0)
        if (Cluster.bound == 0) applicationContext.let { c -> Net.main.postDelayed({ try { Cluster.apply(c) } catch (_: Exception) {} }, 3000) }
        super.onDestroy()
    }
    override fun onCreateSession(): Session { CrashLog.install(this); AdBlock.init(this); return CarHubSession() }
    // Cars that offer the screen behind the steering wheel ask for a second session for it.
    override fun onCreateSession(info: androidx.car.app.SessionInfo): Session =
        if (info.displayType == androidx.car.app.SessionInfo.DISPLAY_TYPE_CLUSTER) ClusterSession() else onCreateSession()
}

/** The same car app, also offering the screen behind the steering wheel (Settings: only when the user turns it on). */
class CarHubClusterService : CarHubService()

class CarHubSession : Session() {
    // Simple controls (cars with a knob) now open Wayside's normal car screen, with a highlight the knob moves;
    // Android Auto's own lists stay one button away (the menu button).
    override fun onCreateScreen(intent: Intent): Screen {
        // Day or night as the car says (its light sensor or headlights); forgotten when the session ends.
        try { Night.setCarDark(carContext.isDarkMode) } catch (_: Exception) {}
        lifecycle.addObserver(object : androidx.lifecycle.DefaultLifecycleObserver {
            override fun onDestroy(owner: androidx.lifecycle.LifecycleOwner) { Night.setCarDark(null) }
        })
        return BrowserScreen(carContext, simple = Prefs.simpleControls(carContext))
    }

    override fun onCarConfigurationChanged(newConfiguration: android.content.res.Configuration) {
        try { Night.setCarDark(carContext.isDarkMode) } catch (_: Exception) {}
    }
}

class BrowserScreen(carContext: CarContext, private val simple: Boolean = false) : Screen(carContext), SurfaceCallback {

    init {
        CarController.claim(this)
        // Android Auto can drop the connection while the car screen is still being made: the call then throws
        // ("Accessed the car host after it became invalidated"); that session is already over, so nothing to do.
        try { carContext.getCarService(AppManager::class.java).setSurfaceCallback(this); CarLog.add(carContext, "car screen opened") } catch (e: Exception) { CarLog.error(carContext, "setSurfaceCallback", e) }
        CarController.openKeyboard = { try { screenManager.push(TypeScreen(carContext)) } catch (e: Exception) { CarLog.error(carContext, "open keyboard", e) } }
        carContext.onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            // On Wayside's home with nothing behind it, Back leaves Wayside.
            override fun handleOnBackPressed() {
                if (CarController.hasBack()) CarController.back()
                else try { carContext.finishCarApp() } catch (e: Exception) { CarLog.error(carContext, "leave on back", e) }
            }
        })
        if (simple) CarController.onPhoneOpen = {
            // A link sent from the phone: show the play screen, whatever menu was open.
            CarController.simpleKind = "web"
            try { screenManager.popToRoot(); invalidate() } catch (_: Exception) {}
        }
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                // A newer car screen may already have taken over (reconnected while Wayside was running):
                // then its picture and buttons are left alone.
                if (!CarController.isOwner(this@BrowserScreen)) return
                CarController.openKeyboard = null
                if (simple) CarController.onPhoneOpen = null
                CarController.releaseBy(this@BrowserScreen)
            }
        })
    }

    private var tipShown = false

    private fun openMenu() { try { screenManager.push(SimpleHomeScreen(carContext)) } catch (e: Exception) { CarLog.error(carContext, "open menu", e) } }

    /**
     * Simple controls (knob or touchpad): Wayside's normal screen with a highlight. ▲ ▼ ◀ ▶ move it a row or an
     * item at a time, ✓ opens what's highlighted, the menu button opens Android Auto's own lists. Turning the
     * knob only goes from button to button, so in move mode (the four-arrow pan button) turning moves the
     * highlight itself, nudging moves it up, down, left or right, and pressing opens.
     */
    private fun simpleTemplate(): Template {
        fun act(icon: Int, onClick: () -> Unit) = Action.Builder()
            .setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, icon)).build())
            .setOnClickListener { onClick() }.build()
        val strip = ActionStrip.Builder()
            .addAction(act(R.drawable.ic_focus_select) { CarController.focusSelect() })
            .addAction(act(R.drawable.ic_focus_up) { CarController.focusMove("up") })
            .addAction(act(R.drawable.ic_focus_down) { CarController.focusMove("down") })
            .addAction(act(R.drawable.ms_list) { openMenu() })
            .build()
        val map = ActionStrip.Builder()
            .addAction(Action.PAN)
            .addAction(act(R.drawable.ic_focus_left) { CarController.focusMove("left") })
            .addAction(act(R.drawable.ic_focus_right) { CarController.focusMove("right") })
            .addAction(act(R.drawable.ic_home) { CarController.home() })
            .build()
        if (!tipShown) {
            tipShown = true
            try { CarToast.makeText(carContext, tr("Knob tip: choose the move button (four arrows) and press it, then turn the knob to move the highlight and press to open."), CarToast.LENGTH_LONG).show() } catch (_: Exception) {}
        }
        return NavigationTemplate.Builder().setActionStrip(strip).setMapActionStrip(map)
            .setPanModeListener { CarController.panMode = it }.build()
    }

    override fun onGetTemplate(): Template {
        if (simple) return simpleTemplate()
        fun act(title: String, onClick: () -> Unit) =
            Action.Builder().setTitle(title).setOnClickListener { onClick() }.build()

        // Android Auto draws these itself, on top of everything, so they stay reachable when its floating bar covers
        // part of Wayside or a full-screen video has hidden Wayside's own sidebar. Back always leads out of a video.
        val back = Action.Builder()
            .setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_back)).build())
            .setOnClickListener { CarController.back() }.build()
        val strip = ActionStrip.Builder()
            .addAction(back)
            .addAction(act("⌂") { CarController.home() })
            .build()

        return NavigationTemplate.Builder()
            .setActionStrip(strip)
            .setMapActionStrip(ActionStrip.Builder().addAction(Action.PAN).build())
            .setPanModeListener { CarController.panMode = it } // a knob in move mode moves Wayside's highlight
            .build()
    }

    // ---------- surface ----------
    override fun onSurfaceAvailable(surfaceContainer: SurfaceContainer) {
        CarController.claim(this)
        CarController.attachSurface(carContext, surfaceContainer)
    }

    override fun onSurfaceDestroyed(surfaceContainer: SurfaceContainer) {
        if (CarController.isOwner(this)) CarController.detachSurface()
    }
    /** Android Auto covers part of the screen (a side panel with the media card or a widget): fit inside the rest. */
    override fun onVisibleAreaChanged(visibleArea: android.graphics.Rect) = CarController.setVisibleArea(visibleArea)

    /** The part nothing of Android Auto's ever floats over, including what only shows now and then. */
    override fun onStableAreaChanged(stableArea: android.graphics.Rect) = CarController.setStableArea(stableArea)

    override fun onClick(x: Float, y: Float) = CarController.onClick(x, y)
    override fun onScroll(distanceX: Float, distanceY: Float) = CarController.onScroll(distanceX, distanceY)
    override fun onScale(focusX: Float, focusY: Float, scaleFactor: Float) = CarController.onScale(focusX, focusY, scaleFactor)
    override fun onFling(velocityX: Float, velocityY: Float) = CarController.onFling(velocityX, velocityY)

}

/** Android Auto keyboard: types into the field you tapped, or opens a web address / search. */
class TypeScreen(carContext: CarContext) : Screen(carContext) {
    override fun onGetTemplate(): Template =
        SearchTemplate.Builder(object : SearchTemplate.SearchCallback {
            override fun onSearchTextChanged(searchText: String) {}
            override fun onSearchSubmitted(searchText: String) {
                CarController.typeText(searchText)
                screenManager.pop()
            }
        })
            .setHeaderAction(Action.BACK)
            .setShowKeyboardByDefault(true)
            .setSearchHint(tr("Text, web address or search"))
            .setItemList(ItemList.Builder().setNoItemsMessage(tr("Press search on the keyboard to send")).build())
            .build()
}

// ---------- Simple controls: Android Auto's own lists, for cars with a knob or touchpad instead of a touchscreen ----------

/** How many rows this car shows in a list (it differs per car). */
private fun listLimit(c: CarContext): Int {
    val n = try {
        c.getCarService(ConstraintManager::class.java).getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
    } catch (e: Exception) { 6 }
    return n.coerceAtLeast(1)
}

private fun rowIcon(c: CarContext, res: Int) = CarIcon.Builder(IconCompat.createWithResource(c, res)).build()

/** Sends the choice to the picture and goes back to the play screen underneath. */
private fun Screen.simplePlay(kind: String, action: (CarUi) -> Unit) {
    CarController.simpleKind = kind
    CarController.whenUi(action)
    try { screenManager.popToRoot() } catch (_: Exception) {}
}

/** The menu: every tile of the car's home, in your order. [from] is where this page of a long list starts. */
class SimpleHomeScreen(carContext: CarContext, private val from: Int = 0) : Screen(carContext) {
    override fun onGetTemplate(): Template {
        val c = carContext
        val sites = Sites.load(c)
        val list = ItemList.Builder().setNoItemsMessage(tr("Add your services in Wayside on your phone."))
        fun row(title: String, icon: Int, browsable: Boolean = false, onClick: () -> Unit) = Row.Builder()
            .setTitle(title.ifBlank { "Wayside" }).setImage(rowIcon(c, icon)).setBrowsable(browsable).setOnClickListener { onClick() }.build()
        val rows = ArrayList<Row>()
        for (t in Tiles.visible(c)) {
            val look = Look.tile(t.key, t.label)
            rows += when {
                t.key == "b:tv" -> row(tr("Live TV"), R.drawable.ic_tv, true) { screenManager.push(SimpleTvScreen(c)) }
                t.key == "b:videos" -> row(tr("Phone videos"), R.drawable.ms_video, true) { screenManager.push(SimpleVideosScreen(c)) }
                t.key.startsWith("s:") -> {
                    val s = sites.firstOrNull { it.url == t.key.removePrefix("s:") } ?: continue
                    row(s.name, R.drawable.ms_web) { simplePlay("web") { it.open(s) } }
                }
                else -> row(look.label, look.icon) {
                    simplePlay(if (t.key == "b:web") "web" else "other") { ui ->
                        ui.openFromPhone(t.key)?.let { why -> CarToast.makeText(c, why, CarToast.LENGTH_SHORT).show() }
                    }
                }
            }
        }
        // More tiles than this car shows in one list: the last row leads to the rest.
        val limit = listLimit(c)
        val left = rows.drop(from)
        if (left.size <= limit || limit < 2) left.take(limit).forEach { list.addItem(it) }
        else {
            left.take(limit - 1).forEach { list.addItem(it) }
            list.addItem(row(tr("More"), R.drawable.ms_list, true) { screenManager.push(SimpleHomeScreen(c, from + limit - 1)) })
        }
        return ListTemplate.Builder().setTitle(tr("Wayside")).setHeaderAction(Action.BACK).setSingleList(list.build()).build()
    }
}

/** Live TV: favourites first, then the channels watched last, then the rest, as many as the car shows. */
class SimpleTvScreen(carContext: CarContext) : Screen(carContext) {
    private val changed: () -> Unit = { invalidate() }

    init {
        TvRepo.addListener(changed)
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) { TvRepo.removeListener(changed) }
        })
        TvRepo.ensureLoaded(carContext)
    }

    override fun onGetTemplate(): Template {
        val c = carContext
        val t = ListTemplate.Builder().setTitle(tr("Live TV")).setHeaderAction(Action.BACK)
        val all = TvRepo.channels
        if (all.isEmpty() && TvRepo.loading) return t.setLoading(true).build()
        val byKey = all.associateBy { it.key }
        val chans = ((TvRepo.favourites(c) + TvRepo.recents(c)).mapNotNull { byKey[it] } + all).distinctBy { it.key }.take(listLimit(c))
        val keys = chans.map { it.key }
        val list = ItemList.Builder().setNoItemsMessage(tr("No channels yet. Add a TV playlist in Wayside on your phone."))
        chans.forEach { ch ->
            val r = Row.Builder().setTitle(ch.name.ifBlank { tr("Live TV") })
            val now = try { Epg.now(ch)?.title } catch (e: Exception) { null }
            if (!now.isNullOrBlank()) r.addText(now)
            list.addItem(r.setOnClickListener { simplePlay("tv") { it.simplePlayTv(ch.key, keys) } }.build())
        }
        return t.setSingleList(list.build()).build()
    }
}

/** Phone videos, newest first, as many as the car shows. */
class SimpleVideosScreen(carContext: CarContext) : Screen(carContext) {
    private var videos: List<VideosView.Video>? = null

    init {
        val app = carContext.applicationContext
        Net.io.execute {
            val v = VideosView.load(app)
            Net.main.post { if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.CREATED)) { videos = v; invalidate() } }
        }
    }

    override fun onGetTemplate(): Template {
        val c = carContext
        val t = ListTemplate.Builder().setTitle(tr("Phone videos")).setHeaderAction(Action.BACK)
        val vids = videos ?: return t.setLoading(true).build()
        val list = ItemList.Builder().setNoItemsMessage(
            if (PickedVideos.folders(c).isNotEmpty()) tr("No videos in your folders yet.")
            else if (VideosView.hasAccess(c)) tr("No videos saved on this phone yet.")
            else tr("On the phone, open Wayside › Phone videos on the car and tap Allow, so Wayside can show the videos saved on your phone."))
        vids.take(listLimit(c)).forEach { v ->
            val s = v.durationMs / 1000
            val r = Row.Builder().setTitle(v.name.ifBlank { "Video" })
            if (s > 0) r.addText(if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60))
            list.addItem(r.setOnClickListener { simplePlay("video") { it.simplePlayVideo(v.id) } }.build())
        }
        return t.setSingleList(list.build()).build()
    }
}
