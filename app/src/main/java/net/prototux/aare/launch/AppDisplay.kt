package net.prototux.aare.launch

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Surface
import androidx.compose.runtime.mutableStateOf

/**
 * One launched phone app's single virtual display, shared between the car screens that show it:
 * its dashboard card and its full-screen view. They are never on screen at once, so the display
 * moves between them with [attach]/[detach] (`resize` + `setSurface`), and the app — a navigation
 * app with a route running — is not restarted by the switch.
 *
 * [attach] blocks (it connects the privileged helper on first use) and runs off the main thread,
 * as [LaunchedAppSurface] does. Owned by the [CarRuntime][net.prototux.aare.host.CarRuntime], so it
 * outlives either screen and is released when the runtime stops.
 */
class AppDisplay(private val context: Context, val packageName: String) {
    /** The one privileged connection this display's app uses: touches and keys go through it too. */
    val launcher = AppLauncher(context, "display:" + AppLauncher.helperName(packageName))

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var displayId = -1
    @Volatile private var current: Surface? = null
    private val _started = mutableStateOf(false)

    /** Whether the app is started on its display (composable state). */
    val started: Boolean get() = _started.value

    /** Whether a display exists (the app may be resumed on a new surface, not restarted). */
    val hasDisplay: Boolean get() = displayId >= 0

    /**
     * Show this app on [surface]: starts it on the display the first time, then only moves the
     * display there. Returns false if the app could not be started. Blocking; call off the main
     * thread. [wakeMode] is Settings.standaloneWakeMode.
     */
    @Synchronized
    fun attach(surface: Surface, width: Int, height: Int, dpi: Int, wakeMode: Int): Boolean {
        if (displayAlive()) {
            current = surface
            launcher.resize(surface, width, height, dpi)
            return true
        }
        return startNew(surface, width, height, dpi, wakeMode)
    }

    /**
     * Pull the app back onto a display: re-runs the privileged start (a live task moves back,
     * otherwise the app starts fresh). For tapping an already-open app whose screen went blank:
     * re-entry without reconnecting. Blocking; call off the main thread.
     */
    @Synchronized
    fun relaunch(surface: Surface, width: Int, height: Int, dpi: Int, wakeMode: Int): Boolean =
        startNew(surface, width, height, dpi, wakeMode)

    /**
     * Whether the virtual display still exists (the system drops it with the connection, while
     * this object outlives it: attaching to the id afterwards would draw nowhere). Unknown means
     * alive, the old behavior.
     */
    private fun displayAlive(): Boolean {
        if (displayId < 0) return false
        return runCatching {
            context.getSystemService(DisplayManager::class.java)?.getDisplay(displayId) != null
        }.getOrDefault(true)
    }

    private fun startNew(surface: Surface, width: Int, height: Int, dpi: Int, wakeMode: Int): Boolean {
        if (!launcher.connected && !launcher.connect()) return false
        // After connect: the host exists, so the mode actually lands (before start, which reads it).
        launcher.wakeMode(wakeMode)
        val id = launcher.start(surface, width, height, dpi, packageName, keepDisplayAwake = false)
        if (id < 0) {
            Log.w(TAG, "could not start $packageName on a display")
            return false
        }
        current = surface
        displayId = id
        main.post { _started.value = true }
        return true
    }

    /**
     * The surface is going away (its screen left, or it is being replaced): keep the display and
     * the app, stop drawing. A surface that is no longer the current one is ignored, so a screen
     * transition (the new surface comes before the old one is destroyed) can't blank the display.
     */
    @Synchronized
    fun detach(surface: Surface?) {
        if (surface != null && surface !== current) return
        current = null
        launcher.detach()
    }

    fun view(uri: String): Boolean = launcher.view(uri, packageName)

    fun key(eventTime: Long, action: Int, keyCode: Int) = launcher.key(eventTime, action, keyCode)

    fun touchPointers(downTime: Long, eventTime: Long, action: Int, ids: IntArray, xs: FloatArray, ys: FloatArray) =
        launcher.touchPointers(downTime, eventTime, action, ids, xs, ys)

    fun keyboardInCar(inCar: Boolean) = launcher.keyboardInCar(inCar)

    /** Tears the display down for good (the app left the car screen, or AARE stopped). */
    @Synchronized
    fun release() {
        main.post { _started.value = false }
        displayId = -1
        current = null
        launcher.release()
    }

    private companion object {
        const val TAG = "AareAppDisplay"
    }
}
