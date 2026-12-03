package com.yuns.play.android

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.net.URI
import java.util.UUID

data class Video(
    val id: String, val url: String, val title: String, val channel: String, val category: String,
    val channelId: String = "", val thumbnail: String = "", val publishedAt: String = "",
    val providerFetchedAt: Long = 0,
    val channelAvatar: String = "",
) {
    val youtubeId: String? get() = YoutubeVideoLink.id(url)

    companion object {
        fun fromUrl(url: String, title: String, channel: String, category: String): Video? {
            val value = url.trim()
            val uri = runCatching { URI(value) }.getOrNull() ?: return null
            val host = uri.host ?: return null
            if (!uri.scheme.equals("https", true) || host.isEmpty() || uri.userInfo != null) return null
            YoutubeVideoLink.id(value)?.let { youtubeId ->
                return Video("youtube:$youtubeId", YoutubeVideoLink.url(youtubeId), title.trim().ifBlank { youtubeId },
                    channel.trim(), category.trim())
            }
            val id = UUID.nameUUIDFromBytes(value.toByteArray(Charsets.UTF_8)).toString()
            return Video(id, value, title.trim().ifBlank { host }, channel.trim(), category.trim())
        }
    }
}

data class Folder(val id: Long, val parent: Long?, val name: String, val uuid: String = "")
data class Watch(val video: Video, val position: Long, val duration: Long, val watchedAt: Long) {
    val resumePosition: Long
        get() = if (duration <= 0 || position < 3_000 || position >= duration - 3_000) 0 else position
}
data class SavedReference(val folder: Long, val videoId: String, val uuid: String)
data class LibrarySnapshot(
    val videos: List<Video>,
    val folders: List<Folder>,
    val saved: List<SavedReference>,
    val history: List<Watch>,
)

// A transport can consume snapshots without depending on SQLite or the UI.
interface LibrarySyncSource {
    fun snapshot(): LibrarySnapshot

    fun portableSnapshot(): PortableLibrarySnapshot {
        val library = snapshot()
        val folders = library.folders.associateBy(Folder::id)
        return PortableLibrarySnapshot(
            folders = library.folders.map { folder ->
                SyncFolder(folder.uuid, folder.parent?.let { folders[it]?.uuid }, folder.name)
            },
            entries = library.saved.mapNotNull { item ->
                folders[item.folder]?.let { SyncEntry(item.uuid, it.uuid, item.videoId) }
            },
        )
    }
}

data class SyncFolder(val uuid: String, val parentUuid: String?, val name: String)
data class SyncEntry(val uuid: String, val folderUuid: String, val videoId: String)
data class PortableLibrarySnapshot(val folders: List<SyncFolder>, val entries: List<SyncEntry>)

class LibraryStore(context: Context) : SQLiteOpenHelper(context, "library.db", null, 4), LibrarySyncSource {
    companion object {
        const val ROOT = 1L

        @Volatile private var instance: LibraryStore? = null

        fun shared(context: Context): LibraryStore = instance ?: synchronized(this) {
            instance ?: LibraryStore(context.applicationContext).also { instance = it }
        }
    }

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE video(id TEXT PRIMARY KEY, url TEXT NOT NULL, title TEXT NOT NULL, channel TEXT NOT NULL, category TEXT NOT NULL)")
        db.execSQL("CREATE TABLE folder(id INTEGER PRIMARY KEY AUTOINCREMENT, parent INTEGER REFERENCES folder(id) ON DELETE CASCADE, name TEXT NOT NULL)")
        db.execSQL("CREATE TABLE saved(folder INTEGER REFERENCES folder(id) ON DELETE CASCADE, video TEXT REFERENCES video(id) ON DELETE CASCADE, PRIMARY KEY(folder,video))")
        db.execSQL("CREATE TABLE history(video TEXT PRIMARY KEY REFERENCES video(id) ON DELETE CASCADE, position INTEGER NOT NULL, duration INTEGER NOT NULL, watched INTEGER NOT NULL)")
        db.execSQL("INSERT INTO folder(id,name) VALUES(1,'')")
        addProviderMetadata(db)
        addChannelAvatar(db)
        addSyncIdentifiers(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) addProviderMetadata(db)
        if (oldVersion < 3) addChannelAvatar(db)
        if (oldVersion < 4) addSyncIdentifiers(db)
    }

    private fun addProviderMetadata(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE video ADD COLUMN channel_id TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE video ADD COLUMN thumbnail TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE video ADD COLUMN published TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE video ADD COLUMN provider_fetched INTEGER NOT NULL DEFAULT 0")
    }

    private fun addChannelAvatar(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE video ADD COLUMN channel_avatar TEXT NOT NULL DEFAULT ''")
    }

    private fun addSyncIdentifiers(db: SQLiteDatabase) {
        val uuid = "lower(hex(randomblob(4)) || '-' || hex(randomblob(2)) || '-4' || " +
            "substr(hex(randomblob(2)),2) || '-8' || substr(hex(randomblob(2)),2) || '-' || hex(randomblob(6)))"
        db.execSQL("ALTER TABLE folder ADD COLUMN uuid TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE saved ADD COLUMN uuid TEXT NOT NULL DEFAULT ''")
        db.execSQL("UPDATE folder SET uuid=$uuid")
        db.execSQL("UPDATE saved SET uuid=$uuid")
        db.execSQL("CREATE UNIQUE INDEX folder_uuid ON folder(uuid)")
        db.execSQL("CREATE UNIQUE INDEX saved_uuid ON saved(uuid)")
        db.execSQL("CREATE TABLE search_history(term TEXT PRIMARY KEY NOT NULL, used INTEGER NOT NULL)")
    }

    fun searchHistory(): List<String> = readableDatabase.read(
        "SELECT term FROM search_history ORDER BY used DESC LIMIT 30",
    ) { getString(0) }

    fun recordSearch(query: String) {
        val term = query.trim().take(200)
        if (term.isEmpty()) return
        val db = writableDatabase
        db.execSQL("INSERT OR REPLACE INTO search_history(term,used) VALUES (?,?)",
            arrayOf(term, System.currentTimeMillis()))
        db.execSQL("DELETE FROM search_history WHERE term NOT IN (SELECT term FROM search_history ORDER BY used DESC LIMIT 30)")
    }

    fun clearSearchHistory() { writableDatabase.delete("search_history", null, null) }

    fun putVideo(video: Video) {
        val values = ContentValues().apply {
            put("id", video.id); put("url", video.url); put("title", video.title)
            put("channel", video.channel); put("category", video.category)
            put("channel_id", video.channelId); put("thumbnail", video.thumbnail); put("published", video.publishedAt)
            put("provider_fetched", video.providerFetchedAt)
            put("channel_avatar", video.channelAvatar)
        }
        val db = writableDatabase
        if (db.insertWithOnConflict("video", null, values, SQLiteDatabase.CONFLICT_IGNORE) == -1L) {
            db.update("video", values, "id=?", arrayOf(video.id))
        }
    }

    fun putVideos(videos: List<Video>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            videos.forEach(::putVideo)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun folder(name: String, parent: Long): Long = writableDatabase.insertOrThrow(
        "folder", null, ContentValues().apply {
            put("parent", parent); put("name", name.trim()); put("uuid", UUID.randomUUID().toString())
        }
    )

    fun rename(id: Long, name: String) {
        if (id != ROOT) writableDatabase.update(
            "folder", ContentValues().apply { put("name", name.trim()) }, "id=?", arrayOf(id.toString())
        )
    }

    fun deleteFolder(id: Long) {
        if (id != ROOT) writableDatabase.delete("folder", "id=?", arrayOf(id.toString()))
    }

    fun save(video: String, folder: Long) {
        writableDatabase.insertWithOnConflict("saved", null, ContentValues().apply {
            put("video", video); put("folder", folder)
            put("uuid", UUID.randomUUID().toString())
        }, SQLiteDatabase.CONFLICT_IGNORE)
    }

    fun remove(video: String, folder: Long) {
        writableDatabase.delete("saved", "video=? AND folder=?", arrayOf(video, folder.toString()))
    }

    fun move(video: String, from: Long, to: Long) {
        if (from == to) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            val updated = db.updateWithOnConflict("saved", ContentValues().apply { put("folder", to) },
                "video=? AND folder=?", arrayOf(video, from.toString()), SQLiteDatabase.CONFLICT_IGNORE)
            if (updated == 0) remove(video, from)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun record(id: String, position: Long, duration: Long) {
        val db = writableDatabase
        db.execSQL(
            """INSERT OR REPLACE INTO history
                SELECT id, ?, COALESCE(NULLIF(?,0), (SELECT duration FROM history WHERE video=?), 0), ?
                FROM video WHERE id=?""".trimIndent(),
            arrayOf(position, duration, id, System.currentTimeMillis(), id),
        )
    }

    fun clearHistory() { writableDatabase.delete("history", null, null) }

    fun maintain(now: Long = System.currentTimeMillis()) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL(
                """UPDATE video SET title=substr(id, 9), channel='', category='', channel_id='',
                    thumbnail='', published='', provider_fetched=0, channel_avatar=''
                    WHERE provider_fetched > 0 AND provider_fetched <= ?""".trimIndent(),
                arrayOf(now - 29L * 24 * 60 * 60 * 1_000),
            )
            db.execSQL("DELETE FROM history WHERE video NOT IN (SELECT video FROM history ORDER BY watched DESC LIMIT 200)")
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override fun snapshot(): LibrarySnapshot {
        val db = readableDatabase
        db.beginTransactionNonExclusive()
        try {
            val result = LibrarySnapshot(
                db.read("SELECT * FROM video ORDER BY title COLLATE NOCASE") { video() },
                db.read("SELECT * FROM folder ORDER BY name COLLATE NOCASE") {
                    Folder(getLong(0), if (isNull(1)) null else getLong(1), getString(2), getString(3))
                },
                db.read("SELECT folder,video,uuid FROM saved") { SavedReference(getLong(0), getString(1), getString(2)) },
                db.read("SELECT v.*,h.position,h.duration,h.watched FROM history h JOIN video v ON v.id=h.video ORDER BY h.watched DESC LIMIT 200") {
                    Watch(video(), getLong(getColumnIndexOrThrow("position")),
                        getLong(getColumnIndexOrThrow("duration")), getLong(getColumnIndexOrThrow("watched")))
                }
            )
            db.setTransactionSuccessful()
            return result
        } finally {
            db.endTransaction()
        }
    }

    private fun Cursor.video() = Video(
        getString(0), getString(1), getString(2), getString(3), getString(4),
        getString(5), getString(6), getString(7), getLong(8), getString(9),
    )

    private fun <T> SQLiteDatabase.read(sql: String, item: Cursor.() -> T): List<T> =
        rawQuery(sql, null).use { cursor ->
            buildList { while (cursor.moveToNext()) add(item(cursor)) }
        }
}

fun LibrarySnapshot.suggestions(candidates: List<Video> = videos): List<Video> =
    LocalRecommendations.suggest(
        candidates.groupBy { it.category.takeIf(String::isNotBlank) }
            .map { (topic, entries) -> RecommendationShelf(entries, topic) },
        history,
    )
