package app.wayside

import android.app.Activity
import android.content.Intent
import android.widget.LinearLayout
import app.wayside.core.Family
import app.wayside.core.History

/**
 * 5.0's phone tabs next to Home (the launchpad) and Settings: Explore (everything Wayside has, by Watch / Listen /
 * Play / Relax) and Library (your favourites and what you played). Every row opens a screen that already exists.
 */
class PhoneTabs(private val a: Activity, private val u: PhoneUi, private val rerender: () -> Unit) {

    private class Entry(val section: String, val title: String, val sub: String, val icon: Int, val open: () -> Unit)

    private fun go(cls: Class<*>) = a.startActivity(Intent(a, cls))

    fun explore(list: LinearLayout) {
        list.removeAllViews()
        val c = a
        val all = listOf(
            // Watch, in two parts: Live TV from the user's own IPTV playlists, then streaming services and videos.
            Family.WATCH to listOf(
                Entry("b:tv", tr("Live TV"), tr("Channels, the guide, favourites and recordings"), R.drawable.ic_tv) { go(app.wayside.tv.PhoneLiveTvActivity::class.java) },
                Entry("b:tv", tr("IPTV playlists"), tr("Your M3U or Xtream playlists, backup order, expiry, folders"), R.drawable.ms_folder) { go(app.wayside.tv.PhoneTvActivity::class.java) },
            ),
            Family.WATCH to listOf(
                Entry("x:streaming", tr("Streaming services"), tr("Sign in once, send a service to the car"), R.drawable.ms_video) { go(StreamingActivity::class.java) },
                Entry("b:media", tr("My media"), "Your Jellyfin library", R.drawable.ms_folder) { go(MediaServersActivity::class.java) },
                Entry("b:videos", tr("Phone videos"), tr("The videos saved on this phone, on the car"), R.drawable.ms_video) {
                    if (VideosView.hasAccess(a)) android.widget.Toast.makeText(a, tr("On · the Phone videos tile plays the videos saved on this phone"), android.widget.Toast.LENGTH_LONG).show()
                    else a.startActivity(android.content.Intent(a, WelcomeActivity::class.java).putExtra(WelcomeActivity.EXTRA_PAGE, WelcomeActivity.P_PERMS))
                },
            ),
            Family.LISTEN to listOf(
                Entry("b:music", tr("My music"), tr("Songs from folders you pick on this phone"), R.drawable.ms_music) { go(MusicActivity::class.java) },
            ),
            Family.RELAX to listOf(
                Entry("b:spaceship", tr("Cockpit"), tr("Painted dashboards with live gauges"), R.drawable.ms_rocket) { go(CockpitPickerActivity::class.java) },
                Entry("b:pause", tr("Break"), tr("A break timer, ambience and your photos; charging in EV mode"), R.drawable.ms_timer) { go(PauseActivity::class.java) },
                Entry("b:saver", tr("Screensaver"), tr("Aerial videos while you wait"), R.drawable.ms_landscape) { go(ScreensaverSettingsActivity::class.java) },
            ),
            Family.HOME to listOf(
                Entry("x:phone", tr("Phone apps and screen"), tr("Your phone's apps on the car"), R.drawable.ms_apps) { go(PhoneAppsActivity::class.java) },
                Entry("x:sport", tr("Sport"), tr("Your teams' next games"), R.drawable.ms_stadium) { go(TeamsActivity::class.java) },
            ),
        )
        val names = mapOf(Family.WATCH to tr("Watch"), Family.LISTEN to tr("Listen"), Family.RELAX to tr("Relax"), Family.HOME to tr("More"))
        all.forEach { (f, entries) ->
            val on = entries.filter { Tiles.on(c, it.section) }
            if (on.isEmpty()) return@forEach
            list.addView(u.section(if (f == Family.WATCH) (if (entries.first().section == "b:tv") tr("Watch · Live TV (IPTV)") else tr("Watch · Streaming and video")) else names[f] ?: ""))
            val card = u.card()
            on.forEach { e -> u.addRow(card, u.row(u.icon(res = e.icon), e.title, e.sub, e.open, u.chevron())) }
            list.addView(card)
        }
        list.addView(u.note(tr("Sections you turned off in Settings › Sections don't show here.")))
    }

    fun library(list: LinearLayout) {
        list.removeAllViews()
        val c = a
        // What you played (music and books): only on this phone.
        list.addView(u.section(tr("Recently played")))
        val hc = u.card()
        val h = History.all(c)
        when {
            !History.isOn(c) -> u.addRow(hc, u.row(null, tr("History is off"), tr("Wayside doesn't keep what you play.")))
            h.isEmpty() -> u.addRow(hc, u.row(null, tr("Nothing yet"), tr("What you play shows up here.")))
            else -> h.take(20).forEach { e -> u.addRow(hc, u.row(u.icon(res = when (e.type) { "music" -> R.drawable.ms_music; else -> R.drawable.ms_book }), e.title, typeLabel(e.type))) }
        }
        list.addView(hc)
        val on = History.isOn(c)
        val ctl = u.card()
        u.addRow(ctl, u.row(null, tr("Keep a history"), tr("Only on this phone, never sent anywhere"), null,
            u.pill(if (on) tr("On") else tr("Off"), if (on) PhoneUi.GREEN else PhoneUi.MUTED, filled = on) { History.setOn(c, !on); rerender() }))
        if (on && h.isNotEmpty()) u.addRow(ctl, u.row(null, tr("Clear history"), null, null, u.pill(tr("Clear"), PhoneUi.RED) {
            android.app.AlertDialog.Builder(a).setMessage(tr("Clear what you played?"))
                .setPositiveButton(tr("Clear")) { _, _ -> History.clear(c); rerender() }.setNegativeButton(tr("Cancel"), null).show()
        }))
        list.addView(ctl, u.lp(10))

        // Continue watching (the services' pages you were on)
        val watched = WatchStore.all(c)
        if (watched.isNotEmpty() && Tiles.on(c, "x:continue")) {
            list.addView(u.section(tr("Continue watching")))
            val wc = u.card()
            watched.take(12).forEach { w -> u.addRow(wc, u.row(u.icon(res = R.drawable.ms_video), w.title, null)) }
            list.addView(wc)
        }
    }

    private fun typeLabel(t: String) = when (t) { "book" -> tr("Books"); "music" -> tr("My music"); else -> t }
}
