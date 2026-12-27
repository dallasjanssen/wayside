package app.wayside

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import app.wayside.core.Permissions

/**
 * The first time Wayside opens (7 steps, Skip on every page; existing users don't see it again):
 * 1 · Welcome. 2 · Safety. 3 · What to set up first. 4 · Is Wayside installed so Android Auto shows it?
 * 5 · Permissions, one at a time. 6 · Notifications. 7 · Ready: what's set, and what opens next.
 * Settings › Permissions opens step 5 again ([EXTRA_PAGE]).
 */
class WelcomeActivity : AppCompatActivity() {
    private lateinit var u: PhoneUi
    private var page = 0
    private var picked: Class<*>? = null
    /** Opened from Settings on one step: Next and Back close it instead of moving on. */
    private var alone = false
    private lateinit var content: FrameLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        u = PhoneUi(this)
        content = FrameLayout(this)
        window.decorView.setBackgroundColor(NAVY)
        setContentView(content)
        page = savedInstanceState?.getInt("page") ?: if (intent.hasExtra(EXTRA_PAGE)) intent.getIntExtra(EXTRA_PAGE, 0) else Prefs.sp(this).getInt(AT, 0)
        alone = intent.hasExtra(EXTRA_PAGE)
        picked = savedInstanceState?.getString("picked")?.let { try { Class.forName(it) } catch (_: Exception) { null } }
        // From now on Wayside opens on its normal home page. The guide counts as done only once it's finished or
        // skipped: if Wayside is reinstalled or closed half way (the Android Auto fix does that), it opens again.
        Sites.save(this, Sites.load(this))
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (page > 0 && !alone) show(page - 1) else finish() }
        })
        show(page)
    }

    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putInt("page", page); picked?.let { out.putString("picked", it.name) } }
    override fun onResume() {
        super.onResume()
        if (page == P_CHECK) { AaInstall.resumePending(this); show(P_CHECK) } // back from Settings or the installer: carry on, check again
        if (page == P_PERMS || page == P_NOTIFY) show(page) // back from Android's settings: read the real state again
    }

    @Deprecated("Android's installer answers here")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == AaInstall.REQ_INSTALL) { AaInstall.onInstallerResult(this, resultCode); if (page == P_CHECK) show(P_CHECK) }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (page == P_PERMS || page == P_NOTIFY) show(page)
    }

    private fun show(p: Int) {
        page = p
        if (!alone) Prefs.sp(this).edit().putInt(AT, p).apply() // a reinstall half way comes back to this page
        content.removeAllViews()
        when (p) {
            P_WELCOME -> welcome()
            P_SAFETY -> safety()
            P_CHOOSE -> choose()
            P_CHECK -> check()
            P_PERMS -> perms()
            P_NOTIFY -> notifications()
            else -> ready()
        }
    }

    private fun markDone() { if (!alone) Prefs.sp(this).edit().putBoolean(DONE, true).putBoolean(DONE_5, true).apply() }

    private fun finishWizard() {
        markDone()
        picked?.let { startActivity(Intent(this, it)) }
        finish()
    }

    // ---------- 1 · welcome ----------

    private fun welcome() {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(u.dp(28), u.dp(40), u.dp(28), u.dp(32)) }
        col.addView(FrameLayout(this).apply {
            addView(ImageView(context).apply { setImageResource(R.drawable.layer_background) }, FrameLayout.LayoutParams(MATCH, MATCH))
            addView(ImageView(context).apply { setImageResource(R.drawable.layer_foreground) }, FrameLayout.LayoutParams(MATCH, MATCH))
            background = u.rounded(NAVY, 40); clipToOutline = true
        }, LinearLayout.LayoutParams(u.dp(150), u.dp(150)))
        col.addView(u.text(tr("Welcome to Wayside"), 30f, bold = true).apply { gravity = Gravity.CENTER; setPadding(0, u.dp(22), 0, 0) })
        col.addView(u.text(tr("Live TV, your streaming services, Jellyfin and more on your car screen."), 16f, CREAM).apply { gravity = Gravity.CENTER; setPadding(0, u.dp(8), 0, u.dp(28)) })
        col.addView(u.bigButton(tr("Let's set it up")) { show(P_SAFETY) }, LinearLayout.LayoutParams(MATCH, WRAP))
        col.addView(skip(), LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = u.dp(10) })
        content.addView(col, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    // ---------- 4 · installation check ----------

    private fun check() {
        val col = column(step(P_CHECK), tr("Is everything installed?"),
            tr("Android Auto only shows apps that look like they came from Google Play. Here's what Wayside sees on this phone."))
        val card = u.card()
        SetupCheck.items(this, null).forEach { item ->
            val mark = when (item.ok) { true -> "✓"; false -> "✗"; else -> "–" }
            val color = when (item.ok) { true -> PhoneUi.GREEN; false -> PhoneUi.RED; else -> PhoneUi.MUTED }
            val label = item.fixLabel; val action = item.fix
            val fix = if (item.ok != true && label != null && action != null) u.pill(label, PhoneUi.BLUE, filled = true) { action(this) } else null
            val icon = u.text(mark, 20f, color, bold = true).apply { gravity = Gravity.CENTER; minWidth = u.dp(28) }
            if (fix != null) u.addRow(card, u.row(icon, item.title, item.detail, null, fix)) else u.addRow(card, u.row(icon, item.title, item.detail))
        }
        col.addView(card)
        col.addView(u.note(tr("You can come back to this any time in Help & settings › Advanced settings and help › Setup check.")))
        nav(col, next = { show(P_PERMS) })
    }

    // ---------- 3 · what to set up first ----------

    private class Choice(val label: String, val note: String, val icon: Int, val color: Int, val target: Class<*>)

    private fun choose() {
        val col = column(step(P_CHOOSE), tr("What would you like to set up first?"),
            tr("Pick one to start with. Everything else stays on Wayside's home page for later."))
        val choices = listOf(
            Choice(tr("Live TV"), tr("Your playlists"), R.drawable.ic_tv, 0xFFB92345.toInt(), app.wayside.tv.PhoneTvActivity::class.java),
            Choice(tr("Streaming"), tr("Your services"), R.drawable.ms_video, 0xFF5B3CC4.toInt(), ServicesActivity::class.java),
            Choice(tr("Phone apps"), tr("Apps on the car"), R.drawable.ms_apps, 0xFF3F4556.toInt(), PhoneAppsActivity::class.java),
            Choice(tr("My media"), "Your Jellyfin library", R.drawable.ms_folder, 0xFF0B5C8A.toInt(), MediaServersActivity::class.java),
        )
        choices.chunked(2).forEach { pair ->
            val row = LinearLayout(this)
            pair.forEach { ch -> row.addView(box(ch), LinearLayout.LayoutParams(0, u.dp(132), 1f).apply { setMargins(u.dp(6), u.dp(6), u.dp(6), u.dp(6)) }) }
            col.addView(row)
        }
        nav(col, next = { show(P_CHECK) }, nextLabel = tr("Decide later"))
    }

    private fun box(ch: Choice): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
        val on = picked == ch.target
        background = u.rounded(if (on) ch.color else PhoneUi.CARD, 18, if (on) Color.WHITE else PhoneUi.LINE)
        addView(ImageView(context).apply { setImageResource(ch.icon); setColorFilter(Color.WHITE) }, LinearLayout.LayoutParams(u.dp(40), u.dp(40)))
        addView(u.text(ch.label, 17f, bold = true).apply { gravity = Gravity.CENTER; setPadding(u.dp(6), u.dp(8), u.dp(6), 0) })
        addView(u.text(ch.note, 12f, if (on) Color.WHITE else PhoneUi.MUTED).apply { gravity = Gravity.CENTER; setPadding(u.dp(6), u.dp(2), u.dp(6), 0) })
        setOnClickListener { picked = ch.target; show(P_CHECK) }
    }

    // ---------- 7 · ready ----------

    private fun ready() {
        val col = column(step(P_READY), tr("You're ready"),
            tr("Here's how Wayside is set up. You can change any of it in Settings."))
        val sum = u.card()
        val granted = Permissions.relevant().count { Permissions.status(this, it) == Permissions.Status.GRANTED }
        val total = Permissions.relevant().size
        u.addRow(sum, u.row(null, tr("Permissions"), tr("%1\$s of %2\$s allowed", granted.toString(), total.toString())))
        u.addRow(sum, u.row(null, tr("Notifications"), if (Permissions.notificationsAllowed(this)) tr("Allowed") else tr("Off")))
        col.addView(sum)
        col.addView(u.bigButton(if (picked != null) tr("Start setting up") else tr("Open Wayside")) { finishWizard() }, u.lp(16))
    }

    // ---------- helpers ----------

    // ---------- 2 · safety ----------

    private fun safety() {
        val col = column(step(P_SAFETY), tr("Safe on the road"),
            tr("Wayside keeps your eyes on the road. Nothing is locked away: every part works whenever you want it."))
        val card = u.card()
        u.addRow(card, u.row(u.icon(res = R.drawable.ms_video, bg = 0xFF26304A.toInt()), tr("Live TV and your services"), tr("Always there when you want them.")))
        u.addRow(card, u.row(u.icon(res = R.drawable.ms_apps, bg = 0xFF26304A.toInt()), tr("On the phone"), tr("Set-up, sign-in and typing happen here.")))
        col.addView(card)
        nav(col, next = { show(P_CHOOSE) })
    }

    // ---------- 5 · permissions ----------

    private fun perms() {
        val col = column(step(P_PERMS), tr("Permissions"),
            tr("Allow only what you want: each one opens Android's own screen. Everything else works without them."))
        val card = u.card()
        val list = Permissions.relevant()
        list.forEach { p ->
            val st = Permissions.status(this, p)
            val right = when {
                st == Permissions.Status.GRANTED -> u.text(tr("Allowed"), 13f, PhoneUi.GREEN, bold = true)
                else -> u.pill(if (st == Permissions.Status.DENIED) tr("Allow in Settings") else tr("Allow"), PhoneUi.BLUE, filled = true) { Permissions.ask(this, p) }
            }
            u.addRow(card, u.row(null, p.title, p.why, null, right))
        }
        col.addView(card)
        val next = list.firstOrNull { Permissions.status(this, it) == Permissions.Status.NOT_SET }
        if (next != null) col.addView(u.bigButton(tr("Allow the next one: %1\$s", next.title), PhoneUi.BLUE, filled = false) { Permissions.ask(this, next) }, u.lp(14))
        col.addView(u.note(tr("Change these any time in Settings › Permissions.")))
        nav(col, next = { if (alone) finish() else show(P_NOTIFY) })
    }

    // ---------- 6 · notifications ----------

    private fun notifications() {
        val col = column(step(P_NOTIFY), tr("Notifications"),
            tr("Wayside can tell you when something needs you. Pick which ones; you can turn them off later."))
        val allowed = Permissions.notificationsAllowed(this)
        val card = u.card()
        Permissions.kinds().forEach { k ->
            val on = Permissions.kindOn(this, k.id)
            u.addRow(card, u.row(null, k.title, k.sub, null, u.pill(if (on) tr("On") else tr("Off"), if (on) PhoneUi.GREEN else PhoneUi.MUTED, filled = on) {
                Permissions.setKind(this, k.id, !on); show(P_NOTIFY)
            }))
        }
        col.addView(card)
        if (!allowed) col.addView(u.bigButton(tr("Allow notifications"), PhoneUi.BLUE) { Permissions.askNotifications(this) }, u.lp(14))
        else col.addView(u.note(tr("Notifications are allowed for Wayside.")))
        Prefs.sp(this).edit().putBoolean(NOTIFY_SEEN, true).apply()
        nav(col, next = { if (alone) finish() else show(P_READY) }, nextLabel = if (allowed) tr("Next") else tr("Continue without notifications"))
    }

    private fun step(p: Int) = tr("Step %1\$s of %2\$s", p.toString(), (P_READY).toString())

    private fun column(step: String, title: String, sub: String): LinearLayout {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(u.dp(18), u.dp(28), u.dp(18), u.dp(24)) }
        col.addView(u.text(step.uppercase(), 12f, POPCORN, bold = true))
        col.addView(u.text(title, 26f, bold = true).apply { setPadding(0, u.dp(6), 0, 0) })
        col.addView(u.text(sub, 14f, PhoneUi.MUTED).apply { setPadding(0, u.dp(6), 0, u.dp(14)) })
        content.addView(ScrollView(this).apply { addView(col) }, FrameLayout.LayoutParams(MATCH, MATCH))
        return col
    }

    private fun nav(col: LinearLayout, next: () -> Unit, nextLabel: String = tr("Next")) {
        col.addView(u.bigButton(nextLabel) { next() }, u.lp(18))
        col.addView(skip(), u.lp(8))
    }

    private fun skip() = u.text(tr("Skip"), 15f, PhoneUi.MUTED, bold = true).apply {
        gravity = Gravity.CENTER; setPadding(0, u.dp(12), 0, u.dp(12))
        setOnClickListener { markDone(); finish() }
    }

    companion object {
        const val DONE = "welcome_done"
        const val EXTRA_PAGE = "page"
        /** The notifications step was shown: Wayside no longer asks for notifications by itself when it opens. */
        const val NOTIFY_SEEN = "notify_step_seen"
        const val P_WELCOME = 0; const val P_SAFETY = 1; const val P_CHOOSE = 2
        const val P_CHECK = 3; const val P_PERMS = 4; const val P_NOTIFY = 5; const val P_READY = 6
        /** 5.0: the guide opens once for everyone, new or updating from 4.x, to set the permissions and the rest. */
        const val DONE_5 = "welcome_done_5b" // "b": beta2 marked it done as soon as it opened, so beta testers see it once more
        private const val AT = "welcome_page_6"

        /** Settings › Advanced: the whole guide again, from the first page. Nothing already set is lost. */
        fun runAgain(c: Context) {
            Prefs.sp(c).edit().remove(DONE_5).remove(AT).apply()
            c.startActivity(Intent(c, WelcomeActivity::class.java))
        }
        fun shouldShow(c: Context) = !Prefs.sp(c).getBoolean(DONE_5, false)
        private const val NAVY = 0xFF0D0F13.toInt()
        private const val CREAM = 0xFFF6EBD3.toInt()
        private const val POPCORN = 0xFFFFC94A.toInt()
        private const val MATCH = FrameLayout.LayoutParams.MATCH_PARENT
        private const val WRAP = FrameLayout.LayoutParams.WRAP_CONTENT
    }
}
