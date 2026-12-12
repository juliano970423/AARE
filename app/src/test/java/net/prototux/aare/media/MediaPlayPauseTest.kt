package net.prototux.aare.media

import androidx.media3.common.Player
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaPlayPauseTest {
    @Test
    fun stoppedPlayerWithAControllerUsesTheCarPlayKey() {
        assertTrue(playNeedsMediaKey(Player.STATE_IDLE, mediaKey = true))
        assertTrue(playNeedsMediaKey(Player.STATE_ENDED, mediaKey = true))
    }

    @Test
    fun noControllerMeansTheUsualPlayPath() {
        assertFalse(playNeedsMediaKey(Player.STATE_IDLE, mediaKey = false))
        assertFalse(playNeedsMediaKey(Player.STATE_ENDED, mediaKey = false))
    }

    @Test
    fun playingPausedOrBufferingKeepTheUsualPlayPause() {
        assertFalse(playNeedsMediaKey(Player.STATE_READY, mediaKey = true))
        assertFalse(playNeedsMediaKey(Player.STATE_BUFFERING, mediaKey = true))
    }
}
