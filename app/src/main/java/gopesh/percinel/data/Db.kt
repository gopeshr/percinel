package gopesh.percinel.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.UUID

const val STATUS_WATCHED = "watched"
const val STATUS_WATCHLIST = "watchlist"

data class Entry(
    val id: Long,
    val tmdbId: Long,
    val mediaType: String,
    val title: String,
    val posterPath: String?,
    val year: Int?,
    // 1–10, or null when watched but not rated yet (and for watchlist items). Stored as 0.0
    // because the column is NOT NULL and older versions sync 0.0 the same way.
    val rating: Double?,
    val watchedAt: Long,
    val notes: String?,
    val status: String = STATUS_WATCHED,
    // Sync identity: [uuid] is stable across devices/reinstalls; [updatedAt] drives
    // newest-wins merge. Blank uuid / 0 updatedAt mean "not yet assigned" — the repo
    // fills them on insert. Local autoincrement [id] is never synced.
    val uuid: String = "",
    val updatedAt: Long = 0L,
    // For series: which season this watch was of (null = whole series / unspecified).
    val season: Int? = null,
    // Soft-delete tombstone. A deleted row stays in the DB (and in sync) so the deletion
    // itself propagates newest-wins — otherwise a stale cloud copy would resurrect it.
    // Hidden from every UI query; only [allForSync] and merge ever see it.
    val deleted: Boolean = false,
)

/**
 * Cached TMDB facts for one title, so stats and the year recap can do maths over a whole library
 * without re-fetching hundreds of films. Purely derived data — never synced, always re-fetchable.
 */
data class Meta(
    val tmdbId: Long,
    val mediaType: String,
    val runtimeMin: Int?,
    val episodes: Int?,
    val seasons: Int?,
    val genres: List<String>,
    val director: String?,
    val cast: List<String>,
    val fetchedAt: Long = 0L,
) {
    val key: String get() = metaKey(mediaType, tmdbId)
}

fun metaKey(mediaType: String, tmdbId: Long) = "$mediaType:$tmdbId"

/** Unit separator — safe inside genre and person names, which can contain commas. */
private const val SEP = "\u001F"

private class DbHelper(ctx: Context) : SQLiteOpenHelper(ctx, "percinel.db", null, 6) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE entries(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                uuid TEXT NOT NULL,
                tmdb_id INTEGER NOT NULL,
                media_type TEXT NOT NULL,
                title TEXT NOT NULL,
                poster_path TEXT,
                year INTEGER,
                rating REAL NOT NULL,
                watched_at INTEGER NOT NULL,
                notes TEXT,
                status TEXT NOT NULL DEFAULT '$STATUS_WATCHED',
                updated_at INTEGER NOT NULL DEFAULT 0,
                season INTEGER,
                deleted INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX idx_uuid ON entries(uuid)")
        db.execSQL("CREATE INDEX idx_watched ON entries(watched_at DESC)")
        createMeta(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE entries ADD COLUMN status TEXT NOT NULL DEFAULT '$STATUS_WATCHED'")
        }
        if (oldVersion < 3) {
            // Add sync columns, then backfill every existing row with a stable UUID and a
            // fresh updated_at so the first cloud sync treats them as current, real records.
            db.execSQL("ALTER TABLE entries ADD COLUMN uuid TEXT")
            db.execSQL("ALTER TABLE entries ADD COLUMN updated_at INTEGER NOT NULL DEFAULT 0")

            val now = System.currentTimeMillis()
            val ids = ArrayList<Long>()
            db.rawQuery("SELECT id FROM entries WHERE uuid IS NULL OR uuid = ''", null).use { c ->
                while (c.moveToNext()) ids.add(c.getLong(0))
            }
            for (id in ids) {
                val v = ContentValues().apply {
                    put("uuid", UUID.randomUUID().toString())
                    put("updated_at", now)
                }
                db.update("entries", v, "id = ?", arrayOf(id.toString()))
            }
            db.execSQL("CREATE UNIQUE INDEX idx_uuid ON entries(uuid)")
        }
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE entries ADD COLUMN season INTEGER")
        }
        if (oldVersion < 5) {
            db.execSQL("ALTER TABLE entries ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 6) {
            createMeta(db)
        }
    }

    // "cast" is a SQL keyword, hence top_cast.
    private fun createMeta(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS meta(
                tmdb_id INTEGER NOT NULL,
                media_type TEXT NOT NULL,
                runtime_min INTEGER,
                episodes INTEGER,
                seasons INTEGER,
                genres TEXT,
                director TEXT,
                top_cast TEXT,
                fetched_at INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY(tmdb_id, media_type)
            )
            """.trimIndent()
        )
    }
}

class Repo(ctx: Context) {
    private val helper = DbHelper(ctx.applicationContext)

    fun list(): List<Entry> {
        val out = ArrayList<Entry>()
        helper.readableDatabase
            .rawQuery("SELECT * FROM entries WHERE status = ? AND deleted = 0 ORDER BY watched_at DESC, id DESC", arrayOf(STATUS_WATCHED))
            .use { c -> while (c.moveToNext()) out.add(c.toEntry()) }
        return out
    }

    fun watchlist(): List<Entry> {
        val out = ArrayList<Entry>()
        helper.readableDatabase
            .rawQuery("SELECT * FROM entries WHERE status = ? AND deleted = 0 ORDER BY id DESC", arrayOf(STATUS_WATCHLIST))
            .use { c -> while (c.moveToNext()) out.add(c.toEntry()) }
        return out
    }

    /** Move a watchlist item into watches, capturing rating/date/notes now. */
    fun markWatched(id: Long, rating: Double?, watchedAt: Long, notes: String?, season: Int? = null) {
        val v = ContentValues().apply {
            put("status", STATUS_WATCHED)
            put("rating", rating ?: 0.0)
            put("watched_at", watchedAt)
            put("notes", notes)
            put("season", season)
            put("updated_at", System.currentTimeMillis())
        }
        helper.writableDatabase.update("entries", v, "id = ?", arrayOf(id.toString()))
    }

    fun get(id: Long): Entry? =
        helper.readableDatabase
            .rawQuery("SELECT * FROM entries WHERE id = ? AND deleted = 0", arrayOf(id.toString()))
            .use { c -> if (c.moveToNext()) c.toEntry() else null }

    fun insert(e: Entry): Long {
        // Preserve an existing uuid/updatedAt (e.g. undo-restore of a synced row); otherwise
        // mint fresh sync identity for a brand-new watch.
        val withMeta = e.copy(
            uuid = e.uuid.ifBlank { UUID.randomUUID().toString() },
            updatedAt = if (e.updatedAt == 0L) System.currentTimeMillis() else e.updatedAt,
        )
        return helper.writableDatabase.insert("entries", null, withMeta.toValues())
    }

    fun update(e: Entry) {
        val v = e.toValues().apply { put("updated_at", System.currentTimeMillis()) }
        helper.writableDatabase.update("entries", v, "id = ?", arrayOf(e.id.toString()))
    }

    /** Soft-delete: tombstone the row so the deletion syncs (newest-wins) instead of a stale
     *  cloud copy resurrecting it. Bumps updated_at so the delete beats the pre-delete version. */
    fun delete(id: Long) {
        val v = ContentValues().apply {
            put("deleted", 1)
            put("updated_at", System.currentTimeMillis())
        }
        helper.writableDatabase.update("entries", v, "id = ?", arrayOf(id.toString()))
    }

    /** Undo a [delete]: clear the tombstone with a fresh updated_at so the restore wins over
     *  the tombstone that may already have reached the cloud. */
    fun restore(ids: List<Long>) {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            val now = System.currentTimeMillis()
            for (id in ids) {
                val v = ContentValues().apply {
                    put("deleted", 0)
                    put("updated_at", now)
                }
                db.update("entries", v, "id = ?", arrayOf(id.toString()))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Tombstone every live row (rather than hard-delete) so a "clear everything" propagates
     *  through sync and wipes the cloud backup too — not just this device. */
    fun clearAll() {
        val v = ContentValues().apply {
            put("deleted", 1)
            put("updated_at", System.currentTimeMillis())
        }
        helper.writableDatabase.update("entries", v, "deleted = 0", null)
    }

    /** All watched viewings of the same film (by TMDb id), newest first. Manual entries (no
     *  tmdbId) can't be grouped reliably, so they stand alone. */
    fun viewingsFor(entry: Entry): List<Entry> {
        if (entry.tmdbId == 0L) return listOf(entry)
        val out = ArrayList<Entry>()
        helper.readableDatabase.rawQuery(
            "SELECT * FROM entries WHERE status = ? AND tmdb_id = ? AND media_type = ? AND deleted = 0 ORDER BY watched_at DESC, id DESC",
            arrayOf(STATUS_WATCHED, entry.tmdbId.toString(), entry.mediaType),
        ).use { c -> while (c.moveToNext()) out.add(c.toEntry()) }
        return out
    }

    /** Every row regardless of status — the full set to sync. */
    fun allForSync(): List<Entry> {
        val out = ArrayList<Entry>()
        helper.readableDatabase.rawQuery("SELECT * FROM entries", null)
            .use { c -> while (c.moveToNext()) out.add(c.toEntry()) }
        return out
    }

    /** Apply a merged set to the local DB, keyed by uuid: insert new rows, update rows whose
     *  incoming updatedAt is newer. Never deletes. */
    fun applyMerge(merged: List<Entry>) {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            for (e in merged) {
                if (e.uuid.isBlank()) continue
                val cur = db.rawQuery("SELECT id, updated_at FROM entries WHERE uuid = ?", arrayOf(e.uuid))
                    .use { if (it.moveToNext()) it.getLong(0) to it.getLong(1) else null }
                if (cur == null) {
                    db.insert("entries", null, e.toValues())
                } else if (e.updatedAt > cur.second) {
                    db.update("entries", e.toValues(), "id = ?", arrayOf(cur.first.toString()))
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // ---------------------------------------------------------------- TMDB metadata cache

    /** Every cached title, keyed by "mediaType:tmdbId". */
    fun allMeta(): Map<String, Meta> {
        val out = HashMap<String, Meta>()
        helper.readableDatabase.rawQuery("SELECT * FROM meta", null).use { c ->
            while (c.moveToNext()) {
                val m = c.toMeta()
                out[m.key] = m
            }
        }
        return out
    }

    fun putMeta(m: Meta) {
        val v = ContentValues().apply {
            put("tmdb_id", m.tmdbId)
            put("media_type", m.mediaType)
            put("runtime_min", m.runtimeMin)
            put("episodes", m.episodes)
            put("seasons", m.seasons)
            put("genres", m.genres.joinToString(SEP))
            put("director", m.director)
            put("top_cast", m.cast.joinToString(SEP))
            put("fetched_at", if (m.fetchedAt == 0L) System.currentTimeMillis() else m.fetchedAt)
        }
        helper.writableDatabase.insertWithOnConflict(
            "meta", null, v, SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    /** Distinct TMDB-linked films in the diary that have no cached metadata yet. */
    fun filmsMissingMeta(): List<Pair<String, Long>> {
        val out = ArrayList<Pair<String, Long>>()
        helper.readableDatabase.rawQuery(
            """
            SELECT DISTINCT e.media_type, e.tmdb_id FROM entries e
            LEFT JOIN meta m ON m.tmdb_id = e.tmdb_id AND m.media_type = e.media_type
            WHERE e.tmdb_id != 0 AND e.deleted = 0 AND m.tmdb_id IS NULL
            """.trimIndent(),
            null,
        ).use { c -> while (c.moveToNext()) out.add(c.getString(0) to c.getLong(1)) }
        return out
    }

    /** Attach TMDb identity to an entry (used to enrich a manual entry). Rating/date/notes untouched. */
    fun linkTmdb(id: Long, tmdbId: Long, mediaType: String, title: String, posterPath: String?, year: Int?) {
        val v = ContentValues().apply {
            put("tmdb_id", tmdbId)
            put("media_type", mediaType)
            put("title", title)
            put("poster_path", posterPath)
            put("year", year)
            put("updated_at", System.currentTimeMillis())
        }
        helper.writableDatabase.update("entries", v, "id = ?", arrayOf(id.toString()))
    }
}

private fun Cursor.toEntry(): Entry {
    fun idx(name: String) = getColumnIndexOrThrow(name)
    return Entry(
        id = getLong(idx("id")),
        tmdbId = getLong(idx("tmdb_id")),
        mediaType = getString(idx("media_type")),
        title = getString(idx("title")),
        posterPath = idx("poster_path").let { if (isNull(it)) null else getString(it) },
        year = idx("year").let { if (isNull(it)) null else getInt(it) },
        rating = getDouble(idx("rating")).takeIf { it > 0.0 },
        watchedAt = getLong(idx("watched_at")),
        notes = idx("notes").let { if (isNull(it)) null else getString(it) },
        status = idx("status").let { if (isNull(it)) STATUS_WATCHED else getString(it) },
        uuid = idx("uuid").let { if (isNull(it)) "" else getString(it) },
        updatedAt = getLong(idx("updated_at")),
        season = idx("season").let { if (isNull(it)) null else getInt(it) },
        deleted = getInt(idx("deleted")) != 0,
    )
}

private fun Cursor.toMeta(): Meta {
    fun idx(name: String) = getColumnIndexOrThrow(name)
    fun strList(name: String): List<String> = idx(name).let {
        if (isNull(it)) emptyList() else getString(it).split(SEP).filter(String::isNotBlank)
    }
    fun intOrNull(name: String): Int? = idx(name).let { if (isNull(it)) null else getInt(it) }
    return Meta(
        tmdbId = getLong(idx("tmdb_id")),
        mediaType = getString(idx("media_type")),
        runtimeMin = intOrNull("runtime_min"),
        episodes = intOrNull("episodes"),
        seasons = intOrNull("seasons"),
        genres = strList("genres"),
        director = idx("director").let { if (isNull(it)) null else getString(it).ifBlank { null } },
        cast = strList("top_cast"),
        fetchedAt = getLong(idx("fetched_at")),
    )
}

private fun Entry.toValues() = ContentValues().apply {
    put("uuid", uuid)
    put("tmdb_id", tmdbId)
    put("media_type", mediaType)
    put("title", title)
    put("poster_path", posterPath)
    put("year", year)
    put("rating", rating ?: 0.0)
    put("watched_at", watchedAt)
    put("notes", notes)
    put("status", status)
    put("updated_at", updatedAt)
    put("season", season)
    put("deleted", if (deleted) 1 else 0)
}
