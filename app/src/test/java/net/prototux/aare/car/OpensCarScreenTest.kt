package net.prototux.aare.car

import android.view.KeyEvent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpensCarScreenTest {
    @Test
    fun theKeysThatOpenAPhoneScreen() {
        assertTrue(opensCarScreen(KeyEvent.KEYCODE_HOME))
        assertTrue(opensCarScreen(CarSession.KEYCODE_MEDIA))
        assertTrue(opensCarScreen(CarSession.KEYCODE_NAVIGATION))
        assertTrue(opensCarScreen(CarSession.KEYCODE_TEL))
    }

    @Test
    fun theCarKeepsItsOwnKeys() {
        assertFalse(opensCarScreen(CarSession.KEYCODE_RADIO))
        assertFalse(opensCarScreen(KeyEvent.KEYCODE_BACK))
        assertFalse(opensCarScreen(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        assertFalse(opensCarScreen(KeyEvent.KEYCODE_DPAD_LEFT))
    }
}
