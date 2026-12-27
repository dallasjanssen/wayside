package app.wayside

import android.app.Activity
import android.content.Intent
import android.widget.LinearLayout

/**
 * 5.0's phone tabs next to Home (the launchpad) and Settings: Explore (everything Wayside has) and Library (what you
 * were watching). Every row opens a screen that already exists.
 */
class PhoneTabs(private val a: Activity, private val u: PhoneUi) {

    private class Entry(val section: String, val title: String, val sub: String, val icon: Int, val open: () -> Unit)

    private fun go(cls: Class<*>) = a.startActivity(Intent(a, cls))

    fun explore(list: LinearLayout) {
        list.removeAllViews()
        val c = a
        val all = listOf(
            // Watch, in two parts: Live TV from the user's own IPTV playlists, then streaming services and videos.
            tr("Watch · Live TV (IPTV)") to listOf(
                Entry("b:tv", tr("Live TV"), tr("Channels, the guide, favourites and recordings"), R.drawable.ic_tv) { go(app.wayside.tv.PhoneLiveTvActivity::class.java) },
                Entry("b:tv", tr("IPTV playlists"), tr("Your M3U or Xtream playlists, backup order, expiry, folders"), R.drawable.ms_folder) { go(app.wayside.tv.PhoneTvActivity::class.java) },
            ),
            tr("Watch · Streaming and video") to listOf(
                Entry("x:streaming", tr("Streaming services"), tr("Sign in once, send a service to the car"), R.drawable.ms_video) { go(StreamingActivity::class.java) },
                Entry("b:media", tr("My media"), "Your Jellyfin library", R.drawable.ms_folder) { go(MediaServersActivity::class.java) },
                Entry("b:videos", tr("Phone videos"), tr("Videos on this phone and in Google Drive, on the car"), R.drawable.ms_video) { go(PickedVideosActivity::class.java) },
            ),
            tr("More") to listOf(
                Entry("x:phone", tr("Phone apps and screen"), tr("Your phone's apps on the car"), R.drawable.ms_apps) { go(PhoneAppsActivity::class.java) },
            ),
        )
        all.forEach { (name, entries) ->
            val on = entries.filter { Tiles.on(c, it.section) }
            if (on.isEmpty()) return@forEach
            list.addView(u.section(name))
            val card = u.card()
            on.forEach { e -> u.addRow(card, u.row(u.icon(res = e.icon), e.title, e.sub, e.open, u.chevron())) }
            list.addView(card)
        }
        list.addView(u.note(tr("Sections you turned off in Settings › Sections don't show here.")))
    }

    fun library(list: LinearLayout) {
        list.removeAllViews()
        val c = a
        // Continue watching (the services' pages you were on)
        val watched = WatchStore.all(c)
        if (watched.isNotEmpty() && Tiles.on(c, "x:continue")) {
            list.addView(u.section(tr("Continue watching")))
            val wc = u.card()
            watched.take(12).forEach { w -> u.addRow(wc, u.row(u.icon(res = R.drawable.ms_video), w.title, null)) }
            list.addView(wc)
        }
    }
}
