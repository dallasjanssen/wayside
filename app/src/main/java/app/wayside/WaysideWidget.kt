package app.wayside

import android.app.Activity
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.RemoteViews
import android.widget.Toast

/**
 * Wayside on the phone's home screen: whether the car is connected and four shortcuts (My media, Live TV,
 * Phone videos, Launchpad). It's redrawn only when the car connection changes, never on a timer. Its colours follow
 * the phone's light or dark theme (res/values and values-night widget_colors.xml).
 */
class WaysideWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = update(c)

    companion object {
        /** The four shortcuts: section key, label, icon. */
        private val SHORTCUTS = listOf(
            Triple("b:media", "My media", R.drawable.ms_folder),
            Triple("b:tv", "Live TV", R.drawable.ic_tv),
            Triple("b:videos", "Phone videos", R.drawable.ms_video),
            Triple("launchpad", "Launchpad", R.drawable.ms_tiles))

        private fun ids(c: Context): IntArray = try {
            AppWidgetManager.getInstance(c).getAppWidgetIds(ComponentName(c, WaysideWidget::class.java))
        } catch (_: Exception) { IntArray(0) }

        /** Redraws every Wayside widget. Any thread. */
        fun update(c: Context) {
            val app = c.applicationContext
            Net.main.post {
                val m = AppWidgetManager.getInstance(app)
                for (id in ids(app)) try { m.updateAppWidget(id, build(app)) } catch (_: Exception) {}
            }
        }

        private fun build(c: Context): RemoteViews = RemoteViews(c.packageName, R.layout.widget_full).apply {
            val inCar = CarController.ui != null
            // Two labels with their colours in the layout, so they follow the phone's light or dark theme.
            setTextViewText(R.id.w_car_on, "● " + tr("In the car")); setTextViewText(R.id.w_car_off, tr("Not in the car"))
            setViewVisibility(R.id.w_car_on, if (inCar) android.view.View.VISIBLE else android.view.View.GONE)
            setViewVisibility(R.id.w_car_off, if (inCar) android.view.View.GONE else android.view.View.VISIBLE)
            val slots = listOf(R.id.w_sc1 to (R.id.w_sc1_icon to R.id.w_sc1_label), R.id.w_sc2 to (R.id.w_sc2_icon to R.id.w_sc2_label),
                R.id.w_sc3 to (R.id.w_sc3_icon to R.id.w_sc3_label), R.id.w_sc4 to (R.id.w_sc4_icon to R.id.w_sc4_label))
            SHORTCUTS.forEachIndexed { i, (key, label, icon) ->
                val (box, parts) = slots[i]
                setImageViewResource(parts.first, icon)
                setTextViewText(parts.second, tr(label))
                setOnClickPendingIntent(box, action(c, key, i + 1))
            }
        }

        private fun action(c: Context, key: String, req: Int): PendingIntent =
            PendingIntent.getActivity(c, 100 + req, Intent(c, WidgetActionActivity::class.java).putExtra("key", key)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}

/**
 * A shortcut tapped on the widget. With the phone connected to the car, the section opens on the car screen.
 * Without the car, the phone's own screen for it opens (Live TV, the launchpad).
 */
class WidgetActionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val key = intent.getStringExtra("key") ?: "launchpad"
        val ui = CarController.ui
        try {
            when (key) {
                "launchpad" -> startActivity(Intent(this, MainActivity::class.java).putExtra("launchpad", true).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                else -> if (ui != null) {
                    val why = ui.openFromPhone(key)
                    Toast.makeText(this, why ?: tr("Opened on the car screen"), Toast.LENGTH_SHORT).show()
                } else when (key) {
                    "b:tv" -> startActivity(Intent(this, app.wayside.tv.PhoneLiveTvActivity::class.java))
                    else -> {
                        Toast.makeText(this, tr("Opens on the car screen: connect the phone to the car"), Toast.LENGTH_LONG).show()
                        startActivity(Intent(this, MainActivity::class.java).putExtra("launchpad", true))
                    }
                }
            }
        } catch (_: Exception) {}
        finish()
        overridePendingTransition(0, 0)
    }
}
