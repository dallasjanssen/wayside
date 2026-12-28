package app.wayside

import android.os.Bundle
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

/** Phone videos, on the phone: allow the videos saved here, and add others from Google Drive or Files. */
class PickedVideosActivity : AppCompatActivity() {
    private lateinit var u: PhoneUi
    private lateinit var col: LinearLayout

    private val pick = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) Net.io.execute {
            PickedVideos.add(applicationContext, uris) // asking a file's name can take a moment with Drive
            Net.main.post { if (!isFinishing) render() }
        }
    }

    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) Net.io.execute {
            PickedVideos.addFolder(applicationContext, tree)
            Net.main.post { if (!isFinishing) render() }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = tr("Phone videos")
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        u = PhoneUi(this)
        col = u.page()
    }

    override fun onResume() { super.onResume(); render() }

    override fun onSupportNavigateUp(): Boolean { finish(); return true }

    private fun render() {
        col.removeAllViews()
        val top = u.card()
        val folders = PickedVideos.folders(this)
        u.addRow(top, u.row(u.icon(res = R.drawable.ms_add), tr("Choose a folder of videos"), tr("The car then lists the videos in your folders, not every video on the phone"), {
            try { pickFolder.launch(null) } catch (_: Exception) { Toast.makeText(this, tr("This phone has no file picker."), Toast.LENGTH_SHORT).show() }
        }, u.chevron()))
        if (folders.isEmpty() && !VideosView.hasAccess(this)) u.addRow(top, u.row(u.icon(res = R.drawable.ms_video), tr("Allow videos saved on this phone"), null, {
            startActivity(android.content.Intent(this, WelcomeActivity::class.java).putExtra(WelcomeActivity.EXTRA_PAGE, WelcomeActivity.P_PERMS))
        }, u.chevron()))
        u.addRow(top, u.row(u.icon(res = R.drawable.ms_add), tr("Add from Google Drive or Files"), tr("In the picker, open the menu and choose Drive"), {
            try { pick.launch(arrayOf("video/*")) } catch (_: Exception) { Toast.makeText(this, tr("This phone has no file picker."), Toast.LENGTH_SHORT).show() }
        }, u.chevron()))
        col.addView(top)

        if (folders.isNotEmpty()) {
            col.addView(u.section(tr("Video folders")))
            val card = u.card()
            folders.forEach { f ->
                u.addRow(card, u.row(null, f.name, null, null, u.pill(tr("Remove"), PhoneUi.RED) { PickedVideos.removeFolder(this, f.uri); render() }))
            }
            col.addView(card)
            col.addView(u.note(tr("Subfolders are included. Android doesn't allow choosing the whole storage or the Download folder itself, so choose a folder inside it.")))
        }

        val added = PickedVideos.all(this)
        if (added.isNotEmpty()) {
            col.addView(u.section(tr("Added videos")))
            val card = u.card()
            added.forEach { v ->
                u.addRow(card, u.row(null, v.name, null, null, u.pill(tr("Remove"), PhoneUi.RED) { PickedVideos.remove(this, v.uri); render() }))
            }
            col.addView(card)
        }
        col.addView(u.note(tr("They show under Phone videos on the car. A video from Drive may need to download before it plays, which uses mobile data away from Wi-Fi.")))
        col.addView(u.space(24))
    }
}
