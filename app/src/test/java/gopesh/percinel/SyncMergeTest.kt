package gopesh.percinel

import gopesh.percinel.data.Entry
import gopesh.percinel.data.STATUS_WATCHED
import gopesh.percinel.data.Sync
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Proves the sync merge never loses data and resolves conflicts newest-wins. */
class SyncMergeTest {

    private fun e(uuid: String, title: String, updatedAt: Long, status: String = STATUS_WATCHED) =
        Entry(
            id = 0, uuid = uuid, tmdbId = 0, mediaType = "movie", title = title,
            posterPath = null, year = 2000, rating = 8.0, watchedAt = 1000, notes = null,
            status = status, updatedAt = updatedAt,
        )

    @Test
    fun union_keeps_everything_and_newest_wins() {
        // Device A (local): a, b, and an OLD copy of c
        val local = listOf(e("a", "A", 1), e("b", "B", 1), e("c", "C-old", 1))
        // Cloud (from device B): a NEWER copy of c, plus a brand-new d
        val remote = listOf(e("c", "C-new", 5), e("d", "D", 1))

        val merged = Sync.merge(local, remote).associateBy { it.uuid }

        assertEquals("nothing lost — all 4 uuids present", 4, merged.size)
        assertEquals("local-only kept", "A", merged["a"]!!.title)
        assertEquals("local-only kept", "B", merged["b"]!!.title)
        assertEquals("remote-only added", "D", merged["d"]!!.title)
        assertEquals("conflict resolved newest-wins", "C-new", merged["c"]!!.title)
    }

    @Test
    fun reinstall_restores_without_deleting_new_local() {
        // The user's story: reinstall after a year. Local has only what was logged since reinstall;
        // cloud has the old library. Result must contain BOTH.
        val freshLocal = listOf(e("new1", "Just Watched", 100))
        val oldCloud = listOf(e("old1", "Old Fav", 1), e("old2", "Another", 1))

        val merged = Sync.merge(freshLocal, oldCloud).map { it.title }.toSet()

        assertTrue(merged.containsAll(setOf("Just Watched", "Old Fav", "Another")))
        assertEquals(3, merged.size)
    }

    @Test
    fun idempotent_no_duplicates_on_repeat() {
        val a = listOf(e("a", "A", 1), e("b", "B", 1))
        val once = Sync.merge(a, a)
        val twice = Sync.merge(once, once)
        assertEquals(2, once.size)
        assertEquals(2, twice.size)
    }

    @Test
    fun serialize_roundtrip_preserves_fields() {
        val list = listOf(e("a", "A", 7), e("b", "B", 9, status = "watchlist"))
        val back = Sync.parse(Sync.serialize(list)).associateBy { it.uuid }
        assertEquals(2, back.size)
        assertEquals("A", back["a"]!!.title)
        assertEquals(7L, back["a"]!!.updatedAt)
        assertEquals("watchlist", back["b"]!!.status)
    }

    @Test
    fun deletion_propagates_and_is_not_resurrected() {
        // The user's complaint: delete a watch on device A; the cloud still has the live copy.
        // The delete is a tombstone with a newer updatedAt, so it must win — not come back.
        val liveInCloud = e("x", "Unwanted", 1)
        val tombstone = e("x", "Unwanted", 5).copy(deleted = true)

        // Pull direction: local deleted it, cloud still live → stays deleted.
        val a = Sync.merge(listOf(tombstone), listOf(liveInCloud)).single { it.uuid == "x" }
        assertTrue("newer tombstone wins over older live copy", a.deleted)

        // Other device pulls the tombstone from cloud → its live copy flips to deleted.
        val b = Sync.merge(listOf(liveInCloud), listOf(tombstone)).single { it.uuid == "x" }
        assertTrue("tombstone from cloud deletes the local live copy", b.deleted)
    }

    @Test
    fun undo_after_delete_wins_over_tombstone() {
        // Delete (tombstone @5) reached the cloud; user hits Undo → restore @9. Restore must win.
        val tombstone = e("x", "Wanted Back", 5).copy(deleted = true)
        val restored = e("x", "Wanted Back", 9).copy(deleted = false)
        val merged = Sync.merge(listOf(restored), listOf(tombstone)).single { it.uuid == "x" }
        assertTrue("newer restore beats the older tombstone", !merged.deleted)
    }

    @Test
    fun deleted_flag_survives_roundtrip() {
        val back = Sync.parse(Sync.serialize(listOf(e("a", "A", 7).copy(deleted = true))))
        assertTrue(back.single().deleted)
    }

    @Test
    fun unrated_survives_a_sync_round_trip() {
        val unrated = e("u", "Rate Later", 1).copy(rating = null)
        val back = Sync.parse(Sync.serialize(listOf(unrated, e("r", "Rated", 1))))
        assertEquals(null, back[0].rating)
        assertEquals(8.0, back[1].rating!!, 0.0)
    }
}
