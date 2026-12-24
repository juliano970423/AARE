package net.prototux.aare.media

import android.media.session.PlaybackState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyNowPlayingTest {
    private fun fields(
        title: String? = "Real Song",
        descriptionTitle: CharSequence? = "Description Song",
        artist: String? = null,
        albumArtist: String? = null,
        subtitle: CharSequence? = null,
        album: String? = null,
        durationMs: Long = 180_000,
        state: Int? = PlaybackState.STATE_PLAYING,
        positionMs: Long = 42_000,
        lastPositionUpdateTime: Long = 5_000,
        fallbackPlaying: Boolean = false,
        fallbackPositionMs: Long = 1_000,
        fallbackDurationMs: Long = 90_000,
        nowMs: Long = 9_000,
    ) = legacyNowPlaying(
        title, descriptionTitle, artist, albumArtist, subtitle, album, durationMs,
        state, positionMs, lastPositionUpdateTime, fallbackPlaying, fallbackPositionMs, fallbackDurationMs, nowMs,
    )

    @Test
    fun legacyMetadataWinsOverStaleMedia3Timeline() {
        val info = fields()
        assertEquals("Real Song", info.title)
        assertEquals(180_000, info.durationMs)
        assertEquals(42_000, info.positionMs)
        assertEquals(5_000, info.sampledAtMs)
        assertTrue(info.playing)
    }

    @Test
    fun descriptionFillsMissingTitleAndArtist() {
        val info = fields(title = null, artist = null, subtitle = "Some Artist")
        assertEquals("Description Song", info.title)
        assertEquals("Some Artist", info.artist)
    }

    @Test
    fun playbackStateNullFallsBackToMedia3() {
        val info = fields(state = null, durationMs = 0, fallbackPlaying = true)
        assertTrue(info.playing)
        assertEquals(1_000, info.positionMs)
        assertEquals(90_000, info.durationMs)
        assertEquals(9_000, info.sampledAtMs)
    }

    @Test
    fun pausedLegacySessionIsNotPlaying() {
        val info = fields(state = PlaybackState.STATE_PAUSED, fallbackPlaying = true)
        assertFalse(info.playing)
    }
}
