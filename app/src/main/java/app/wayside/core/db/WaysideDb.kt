package app.wayside.core.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert

/** A song in a folder you added. [uri] is the document's address, never a file path. */
@Entity(indices = [Index("folder"), Index("artist"), Index("album")])
data class Track(
    @PrimaryKey val uri: String,
    val folder: String,
    val title: String,
    val artist: String = "",
    val album: String = "",
    val durationMs: Long? = null,
    val lastSeen: Long = 0,
)

@Dao
interface MusicDao {
    @Query("SELECT * FROM Track ORDER BY artist COLLATE NOCASE, album COLLATE NOCASE, title COLLATE NOCASE LIMIT :limit OFFSET :offset") fun all(limit: Int = 5000, offset: Int = 0): List<Track>
    @Query("SELECT COUNT(*) FROM Track") fun count(): Int
    @Query("SELECT DISTINCT folder FROM Track") fun folders(): List<String>
    @Upsert fun save(t: List<Track>)
    @Query("DELETE FROM Track WHERE folder = :folder AND lastSeen < :before") fun dropGone(folder: String, before: Long)
    @Query("DELETE FROM Track WHERE folder = :folder") fun removeFolder(folder: String)
    @Query("SELECT * FROM Track WHERE title LIKE :q OR artist LIKE :q OR album LIKE :q ORDER BY title COLLATE NOCASE LIMIT 200") fun search(q: String): List<Track>
}

@Database(entities = [Track::class], version = 1, exportSchema = false)
abstract class WaysideDb : RoomDatabase() {
    abstract fun music(): MusicDao

    companion object {
        @Volatile private var db: WaysideDb? = null
        /** Calls must run off the main thread (Net.io). */
        fun get(c: Context): WaysideDb = db ?: synchronized(this) {
            db ?: Room.databaseBuilder(c.applicationContext, WaysideDb::class.java, "wayside.db").build().also { db = it }
        }
    }
}
