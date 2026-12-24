package net.prototux.aare.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaQueueTest {
    private fun queue(count: Int): List<QueueTrack> =
        (0 until count).map { QueueTrack(it.toLong() + 100, "Song $it", "Artist $it") }

    @Test
    fun knownActiveTrackCentersTheWindowAndKeepsQueueIds() {
        val result = queueAround(queue(60), activeId = 130, title = null, artist = null, before = 5, max = 10)
        assertEquals(10, result.size)
        assertEquals(125, result.first().id)
        assertEquals(5, result.indexOfFirst { it.current })
        assertEquals("Song 30", result[result.indexOfFirst { it.current }].title)
    }

    @Test
    fun unknownActiveIdFallsBackToMetadataTitle() {
        val items = queue(60).toMutableList()
        items[42] = QueueTrack(999, "Real Song", "Real Artist")
        val result = queueAround(items, activeId = -1, title = "Real Song", artist = "Real Artist", before = 5, max = 20)
        val current = result.indexOfFirst { it.current }
        assertEquals(5, current)
        assertEquals(999, result[current].id)
        assertEquals("Real Song", result[current].title)
    }

    @Test
    fun unknownActiveIdUsesArtistToBreakTitleTies() {
        val items = listOf(
            QueueTrack(1, "Same Title", "Artist A"),
            QueueTrack(2, "Same Title", "Artist B"),
            QueueTrack(3, "Other", "Artist C"),
        )
        val result = queueAround(items, activeId = -1, title = "Same Title", artist = "Artist B")
        assertEquals(1, result.indexOfFirst { it.current })
        assertEquals(2, result.first { it.current }.id)
    }

    @Test
    fun ambiguousOrMissingMatchLeavesNothingCurrentAndStableAtStart() {
        val items = listOf(
            QueueTrack(1, "Same Title", "Artist A"),
            QueueTrack(2, "Same Title", "Artist A"),
            QueueTrack(3, "Other", "Artist C"),
        )
        val ambiguous = queueAround(items, activeId = -1, title = "Same Title", artist = "Artist A")
        assertFalse(ambiguous.any { it.current })
        assertEquals(1, ambiguous.first().id)

        val missing = queueAround(items, activeId = -1, title = "Not In Queue", artist = null)
        assertFalse(missing.any { it.current })
        assertEquals(items.size, missing.size)
    }

    @Test
    fun unknownActiveIdWithoutMetadataStartsAtTheFirstTrack() {
        val result = queueAround(queue(30), activeId = -1, title = null, artist = null, before = 5, max = 10)
        assertFalse(result.any { it.current })
        assertEquals(100, result.first().id)
        assertEquals(10, result.size)
    }

    @Test
    fun shortQueueIsNotShown() {
        assertTrue(queueAround(emptyList(), -1, "A", "B").isEmpty())
        assertTrue(queueAround(listOf(QueueTrack(1, "A", "B")), -1, "A", "B").isEmpty())
    }
}
