package app.wayside

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.Gravity
import android.view.WindowManager
import androidx.activity.addCallback
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/** The phone's one main screen: anything that needs fixing, your sources and sites, and Settings. */
class MainActivity : AppCompatActivity() {
    companion object {
        /** On the update notification: install straight away (AaInstall, as if from Google Play). */
        const val EXTRA_INSTALL_UPDATE = "install_update"
    }
    /** Setup problems and updates, above everything else. */
    private lateinit var list: LinearLayout
    /** Your sources, the Home Assistant button and Settings. */
    private lateinit var sources: LinearLayout
    private var pad: LaunchpadView? = null
    private var scroll: ScrollView? = null
    private lateinit var ui: PhoneUi
    private var carUi: CarUi? = null
    /** Whether the phone is connected to Android Auto now (null = not known yet). */
    private var carConnected: Boolean? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AaInstall.reportResult(this)
        CrashLog.install(this)
        AdBlock.init(this)
        if (isOnCarDisplay()) { showCarScreen(); return }
        title = tr("Wayside")
        window.decorView.post { CrashLog.showIfAny(this) }
        // Allow the "source about to expire" alerts, and start the background checks.
        // 5.0: asked in the welcome steps instead; only installs that never saw them are still asked here.
        if (Build.VERSION.SDK_INT >= 33 && !Prefs.sp(this).getBoolean(WelcomeActivity.NOTIFY_SEEN, false) && !WelcomeActivity.shouldShow(this)) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 7)
        app.wayside.tv.TvHealthWorker.schedule(this)
        ui = PhoneUi(this)
        buildPage()
        SetupCheck.watchCar(this, this) { c -> if (c != carConnected) { carConnected = c; window.decorView.post { render() } } }
    }

    private fun buildPage() {
        supportActionBar?.hide()
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        sources = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val lp = LaunchpadView(this, list, sources)
        pad = lp
        val page = ScrollView(this).apply { addView(lp) }
        scroll = page
        window.decorView.setBackgroundColor(Look.of(this).bg)
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(page, LinearLayout.LayoutParams(-1, -1))
        })
        installFromNotification(intent)
    }

    /** Hidden only when the user taps "It works, hide" (per installer, so it comes back if Wayside is reinstalled badly). */
    private fun installerHideKey() = "installer_warn_hidden_" + (Diagnostics.installer(this) ?: "none") + "_" + (Diagnostics.initiator(this) ?: "none")

    /** The update notification's tap: install the new version at once, the way Android Auto expects. Once per tap. */
    private fun installFromNotification(i: Intent?) {
        if (i?.getBooleanExtra(EXTRA_INSTALL_UPDATE, false) != true) return
        i.removeExtra(EXTRA_INSTALL_UPDATE)
        if (i.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return // reopened from Recents: not a new tap
        if (Updates.available(this) != null) AaInstall.start(this, isFix = false)
    }

    private fun installerWarning() = !XposedState.active() && !Diagnostics.aaAccepts(this) &&
        !getSharedPreferences("ui", MODE_PRIVATE).getBoolean(installerHideKey(), false)

    private fun allTexts(v: View): List<TextView> = when (v) {
        is TextView -> listOf(v)
        is ViewGroup -> (0 until v.childCount).flatMap { allTexts(v.getChildAt(it)) }
        else -> emptyList()
    }

    /** The widget's Launchpad shortcut and the update notification, with the screen already open. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent); setIntent(intent)
        if (intent.getBooleanExtra("launchpad", false)) scroll?.scrollTo(0, 0)
        installFromNotification(intent)
    }

    @Deprecated("Android's installer answers here")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == AaInstall.REQ_INSTALL) { AaInstall.onInstallerResult(this, resultCode); render() }
    }

    override fun onResume() {
        super.onResume()
        if (carUi != null) return // on the car's own display there is no phone page
        // First time: the welcome and set-up wizard (it marks the first run as done, even if skipped).
        // Back from "allow installing apps" with the Android Auto fix still to do: the fix carries on and the guide
        // waits, so it doesn't open behind the reinstall; it opens when Wayside comes back reinstalled.
        val fixPending = getSharedPreferences("ui", MODE_PRIVATE).getString("aa_pending", null) != null
        if (installCheckFirst()) Unit // the wizard follows when this is closed
        else if (!fixPending && WelcomeActivity.shouldShow(this)) startActivity(Intent(this, WelcomeActivity::class.java))
        else if (Sites.isFirstRun(this)) Sites.save(this, Sites.load(this))
        AaInstall.resumePending(this)
        render()
        pad?.rebuild(); pad?.start() // sites, favourites or history may have changed
        Updates.check(this) { render() } // a quick look on GitHub, at most every 6 hours
    }

    /** Android Auto opens us on its own display; the phone screen is the default display. */
    private fun isOnCarDisplay(): Boolean {
        @Suppress("DEPRECATION")
        val d: Display? = if (Build.VERSION.SDK_INT >= 30) display else windowManager.defaultDisplay
        return d != null && d.displayId != Display.DEFAULT_DISPLAY
    }

    private fun showCarScreen() {
        supportActionBar?.hide()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val ui = CarUi(this, withToolbar = true)
        carUi = ui
        CarController.activityUi = ui
        setContentView(ui)
        CarMedia.start(this)
        onBackPressedDispatcher.addCallback(this) { if (!ui.handleBack()) finish() }
    }

    override fun onPause() {
        pad?.stop()
        super.onPause()
    }

    override fun onDestroy() {
        carUi?.let { ui ->
            if (CarController.activityUi === ui) CarController.activityUi = null
            ui.destroy()
        }
        super.onDestroy()
    }

    private fun render() {
        if (!::list.isInitialized) return // opened on the car display: no phone page to draw
        renderProblems()
        renderSources()
    }

    /** Setup problems and updates, one card each, in this order. */
    private fun renderProblems() {
        list.removeAllViews()
        problemFixed()
        problemLastStep()
        problemInstaller()
        problemSetup()
        problemUpdate()
    }

    /** The automatic fix worked and Wayside has opened on the car. */
    private fun problemFixed() {
        val u = ui
        if (AaInstall.confirmedCardPending(this)) {
            val card = u.card()
            u.addRow(card, u.row(u.icon(emoji = "🚗"), tr("Wayside opened in Android Auto"), tr("The fix worked: Wayside is on the car screen."), null))
            u.addRow(card, LinearLayout(this).apply {
                setPadding(u.dp(12), u.dp(4), u.dp(12), u.dp(12))
                addView(u.pill(tr("Done"), PhoneUi.MUTED) { AaInstall.confirmedCardDone(this@MainActivity); render() },
                    LinearLayout.LayoutParams(-1, LinearLayout.LayoutParams.WRAP_CONTENT))
            })
            list.addView(card, u.lp(4))
        }
    }

    /** Fixed, but Android Auto may still need Wayside ticked. */
    private fun problemLastStep() {
        val u = ui
        if (!installerWarning() && AaInstall.nextStepPending(this)) {
            val card = u.card()
            u.addRow(card, u.row(u.icon(emoji = "✅"), tr("Fixed: one last step in Android Auto"),
                tr("Open Android Auto › Customize launcher and check that Wayside is ticked. Then connect the car and open Wayside there: this card confirms it once it has opened."), null))
            u.addRow(card, LinearLayout(this).apply {
                setPadding(u.dp(12), u.dp(4), u.dp(12), u.dp(12))
                addView(u.pill(tr("Open Android Auto"), PhoneUi.GREEN, filled = true) { AaInstall.openAndroidAuto(this@MainActivity) },
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = u.dp(8) })
                addView(u.pill(tr("Done"), PhoneUi.MUTED) { AaInstall.nextStepDone(this@MainActivity); render() },
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            })
            list.addView(card, u.lp(4))
        }
    }

    /** Installed in a way Android Auto hides. */
    private fun problemInstaller() {
        val u = ui
        // Installed (or updated) without one of the installers: Android Auto then hides Wayside. The fix is right
        // there: Wayside reinstalls itself through Android's installer as if from Google Play.
        val hideKey = installerHideKey()
        if (installerWarning()) {
            val failed = AaInstall.triedAndFailed(this)
            val risk = AaInstall.brandRisk()
            val skipFix = failed || risk == 2 // on these phones the fix is usually ignored: lead with what works
            val card = u.card()
            u.addRow(card, u.row(u.icon(emoji = "⚠️"), tr("Android Auto is hiding Wayside"),
                if (!failed && risk != 2 && AaInstall.fixCancelled(this)) tr("Installation cancelled: nothing changed. Tap Fix now to try again.")
                else if (failed) tr("The automatic fix didn't work on this phone: Android kept the old installer. Install Wayside with the free AAAI app instead (or AA Enabler, UnknownAuto, KingInstaller): it installs Wayside the way Android Auto expects and tells you about updates.")
                else if (risk == 2) tr("On %1\$s phones, Android usually ignores Wayside's automatic fix. Fix it with the free Shizuku app instead: Wayside reinstalls itself the way Android Auto expects, and nothing is lost. The installer apps below work too.", AaInstall.brandName())
                else tr("Installed by %1\$s, so Wayside doesn't show up in the car. Tap Fix now: Wayside reinstalls itself the way Android Auto expects. Nothing is lost.",
                    Diagnostics.installedBy(this)) + " " + (if (risk == 1) tr("On some %1\$s phones it doesn't work: then use the free AAAI app.", AaInstall.brandName())
                    else tr("Experimental: it may not work on every phone.")), null))
            (card.getChildAt(card.childCount - 1) as? ViewGroup)?.let { allTexts(it).forEach { t -> t.maxLines = 12 } }
            u.addRow(card, LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(u.dp(12), u.dp(4), u.dp(12), u.dp(12))
                // Phones where "Fix now" is usually ignored lead with Shizuku (Wayside reinstalls itself as Google Play).
                addView((if (skipFix) u.pill(tr("Fix with Shizuku"), PhoneUi.GREEN, filled = true) { ShizukuInstall.start(this@MainActivity) }
                    else u.pill(tr("Fix now"), PhoneUi.GREEN, filled = true) { AaInstall.start(this@MainActivity) }).apply {
                    textSize = 15f; setPadding(u.dp(14), u.dp(12), u.dp(14), u.dp(12))
                }, LinearLayout.LayoutParams(-1, LinearLayout.LayoutParams.WRAP_CONTENT))
                if (!skipFix && risk == 1) addView(u.pill(tr("Fix with Shizuku"), PhoneUi.PLAIN) { ShizukuInstall.start(this@MainActivity) },
                    LinearLayout.LayoutParams(-1, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = u.dp(8) })
                if (skipFix) listOf("AAAI" to AaInstall.AAAI, "UnknownAuto" to AaInstall.UNKNOWN_AUTO, "KingInstaller" to AaInstall.KING_INSTALLER)
                    .forEach { (name, link) -> addView(u.pill(name, PhoneUi.PLAIN) { openLink(link) },
                        LinearLayout.LayoutParams(-1, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = u.dp(8) }) }
                addView(LinearLayout(this@MainActivity).apply {
                    setPadding(0, u.dp(8), 0, 0)
                    if (skipFix && !(failed && !AaInstall.retryAllowed(this@MainActivity))) addView(u.pill(tr(if (failed) "Try the fix again" else "Try the fix anyway"), PhoneUi.PLAIN) { AaInstall.start(this@MainActivity) },
                        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = u.dp(8) })
                    else addView(u.pill(tr("How to"), PhoneUi.PLAIN) {
                        val f = "INSTALL.md"
                        openLink("https://github.com/dallasjanssen/wayside/blob/wayside/docs/$f")
                    }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = u.dp(8) })
                    addView(u.pill(tr("It works, hide"), PhoneUi.MUTED) {
                        getSharedPreferences("ui", MODE_PRIVATE).edit().putBoolean(hideKey, true).apply(); render()
                    }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                })
            })
            list.addView(card, u.lp(4))
        }
    }

    /** Setup check problems that keep Wayside off the car (the installer one has its own card). */
    private fun problemSetup() {
        val u = ui
        val broken = SetupCheck.items(this, carConnected).filter { it.ok == false && it.blocksCar }
        if (broken.isNotEmpty()) {
            val card = u.card()
            broken.forEach { item ->
                val fix = item.fix
                val button = if (item.fixLabel != null && fix != null) arrayOf<View>(u.pill(item.fixLabel, PhoneUi.RED) { fix(this) }) else emptyArray()
                u.addRow(card, u.row(u.icon(res = R.drawable.ms_shield, bg = PhoneUi.RED), item.title, item.detail, null, *button))
            }
            list.addView(card, u.lp(4))
        }
    }

    /** A new version is out. */
    private fun problemUpdate() {
        val u = ui
        Updates.available(this)?.let { up ->
            val card = u.card()
            u.addRow(card, u.row(u.icon(res = R.drawable.ms_update, bg = PhoneUi.GREEN), tr("Wayside %1\$s is out", up.version),
                tr("You have %1\$s.", Updates.current(this)) + (if (up.notes.isNotBlank()) "\n" + up.notes else ""), null))
            u.addRow(card, LinearLayout(this).apply {
                gravity = Gravity.END
                setPadding(u.dp(12), u.dp(4), u.dp(12), u.dp(10))
                addView(u.pill(tr("Later"), PhoneUi.MUTED) { Updates.dismiss(this@MainActivity); render() },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = u.dp(8) })
                addView(u.pill(tr("What's new"), PhoneUi.PLAIN) { openLink(Updates.PAGE) },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = u.dp(8) })
                // Downloads it and installs it the way Android Auto expects (as if from Google Play), over this one.
                addView(u.pill(tr("Install"), PhoneUi.GREEN, filled = true) { AaInstall.start(this@MainActivity, isFix = false) })
            })
            list.addView(card, u.lp(4))
        }
    }

    private fun renderSources() {
        sources.removeAllViews()
        val u = ui
        fun go(cls: Class<*>) = startActivity(Intent(this, cls))
        sources.addView(u.section(tr("Your sources")))
        val card = u.card()
        fun source(section: String, title: String, sub: String, icon: Int, open: () -> Unit) {
            if (Tiles.on(this, section)) u.addRow(card, u.row(u.icon(res = icon), title, sub, open, u.chevron()))
        }
        source("x:streaming", tr("Streaming services"), tr("Sign in once, send a service to the car"), R.drawable.ms_video) { go(StreamingActivity::class.java) }
        source("b:tv", tr("Live TV"), tr("Channels, the guide, favourites and recordings"), R.drawable.ic_tv) { go(app.wayside.tv.PhoneLiveTvActivity::class.java) }
        source("b:tv", tr("IPTV playlists"), tr("Add M3U or Xtream playlists, or import from Cable TV"), R.drawable.ms_folder) { go(app.wayside.tv.PhoneTvActivity::class.java) }
        source("b:media", tr("My media"), tr("Your Jellyfin library"), R.drawable.ms_folder) { go(MediaServersActivity::class.java) }
        source("b:videos", tr("Phone videos"), tr("Videos on this phone and in Google Drive, on the car"), R.drawable.ms_video) { go(PickedVideosActivity::class.java) }
        source("x:phone", tr("Phone apps and screen"), tr("Your phone's apps on the car"), R.drawable.ms_apps) { go(PhoneAppsActivity::class.java) }
        val set = GarageButton.isSet(this)
        u.addRow(card, u.row(u.icon(res = R.drawable.ic_garage), if (set) GarageButton.name(this) else tr("Garage or door"),
            if (set) tr("On the car's home screen") + (if (GarageButton.confirm(this)) tr(" · asks for a second tap") else tr(" · works on the first tap"))
            else tr("A button on the car screen that calls a Home Assistant webhook, parked or driving"), { garageDialog() }, u.chevron()))
        sources.addView(card)

        val more = u.card()
        u.addRow(more, u.row(u.icon(res = R.drawable.ms_edit), tr("Settings"), tr("Car screen, sections, backup and help"), { go(SettingsActivity::class.java) }, u.chevron()))
        sources.addView(more, u.lp(16))
    }

    /**
     * After an update (or any start) with Wayside installed in a way Android Auto hides: the first thing on screen,
     * before the set-up guide, once per version.
     */
    private fun installCheckFirst(): Boolean {
        if (!installerWarning()) return false
        val sp = getSharedPreferences("ui", MODE_PRIVATE)
        val v = Updates.current(this)
        if (sp.getString("install_warned_version", null) == v) return false
        sp.edit().putString("install_warned_version", v).apply()
        val risk = AaInstall.brandRisk()
        var fixing = false
        AlertDialog.Builder(this).setTitle(tr("Android Auto is hiding Wayside"))
            .setMessage(tr("This version was installed in a way Android Auto doesn't accept, so Wayside won't show up in the car. Fix it now: Wayside reinstalls itself the way Android Auto expects, and nothing is lost."))
            .setPositiveButton(if (risk == 2) tr("Fix with Shizuku") else tr("Fix now")) { _, _ -> fixing = true; if (risk == 2) ShizukuInstall.start(this) else AaInstall.start(this) }
            .setNeutralButton(tr("See the options")) { _, _ -> scroll?.scrollTo(0, 0) }
            .setNegativeButton(tr("Later"), null)
            // After Fix the guide waits: Wayside reinstalls itself and opens again, and the guide then starts.
            .setOnDismissListener { if (!fixing && WelcomeActivity.shouldShow(this)) startActivity(Intent(this, WelcomeActivity::class.java)) }
            .show()
        return true
    }

    private fun garageDialog() {
        val name = android.widget.EditText(this).apply { hint = tr("Name, e.g. Garage"); setText(if (GarageButton.isSet(this@MainActivity)) GarageButton.name(this@MainActivity) else tr("Garage")); setSingleLine() }
        val url = android.widget.EditText(this).apply {
            hint = "https://your-address/api/webhook/secret-id"; setText(GarageButton.url(this@MainActivity)); setSingleLine()
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
        }
        val twice = android.widget.CheckBox(this).apply { text = tr("Ask for a second tap (safer on a bumpy road)"); isChecked = GarageButton.confirm(this@MainActivity) }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0)
            addView(name); addView(url); addView(twice)
            addView(ui.note(tr("Treat this address like a key: anyone who has it can press the button. It stays on this phone and is left out of backups.")))
        }
        val d = AlertDialog.Builder(this).setTitle(tr("Home Assistant button")).setView(box)
            .setPositiveButton(tr("Save"), null).setNegativeButton(tr("Cancel"), null)
            .apply { if (GarageButton.isSet(this@MainActivity)) setNeutralButton(tr("Remove")) { _, _ -> GarageButton.clear(this@MainActivity); garageChanged() } }
            .show()
        // Checked before closing, so a wrong address can be corrected.
        d.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            val why = GarageButton.problem(url.text.toString())
            if (why != null) url.error = why
            else { GarageButton.save(this, url.text.toString(), name.text.toString(), twice.isChecked); d.dismiss(); garageChanged() }
        }
    }

    private fun garageChanged() { CarController.ui?.let { u -> u.post { u.refreshGarage() } }; render() }

    private fun openLink(url: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))) } catch (e: Exception) { toast(tr("Open %1\$s in your browser", url)) }
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()
}
