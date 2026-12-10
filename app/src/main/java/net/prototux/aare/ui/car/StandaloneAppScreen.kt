package net.prototux.aare.ui.car

import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.host.CarRuntime
import net.prototux.aare.launch.AppDisplay
import net.prototux.aare.launch.AppLauncher
import net.prototux.aare.media.Placeholder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Hosts an ordinary phone app on the car screen (NewPipe, an emulator, a browser app…). A
 * [TextureView] gives its surface to the privileged [AppLauncher], which puts a virtual display
 * there, launches [packageName] on it, and receives the car's touches we forward.
 *
 * Not an Android Auto app, so — like the phone-screen mirror — it is paused while driving unless
 * its driving rule says otherwise: the caller decides, through [driving] (false for a navigation
 * app) and [audioOnly]. The privileged core is device-tested; here it just wires the surface,
 * touches, places to open and lifecycle.
 *
 * A navigation app gets a [sharedDisplay] instead of one of its own: the same virtual display backs
 * its dashboard card, and leaving this screen only detaches the surface, so the app (and its route)
 * keeps running.
 */
@Composable
internal fun StandaloneAppScreen(
    runtime: CarRuntime,
    driving: Boolean,
    packageName: String,
    modifier: Modifier,
    /** While [driving], the app keeps playing under the card ("audio only"), rather than being paused. */
    audioOnly: Boolean = false,
    /** Handles the car's Back instead of the launched app (true if handled), e.g. to close a media app's video. */
    onBack: (() -> Boolean)? = null,
    /**
     * After a drive, hand the app (still running on its display) the new surface instead of
     * relaunching it: for a media app's video, where a relaunch would end playback. Other launched
     * apps keep the relaunch they always had on parking again ("audio only" ones resume too, see below).
     */
    resumeAfterDrive: Boolean = false,
    /** The car app this is the screen of, which Back is looked up by: a media app's video is its media app's. */
    appId: String = CarRuntime.standaloneId(packageName),
    /** The runtime's display for this app, shared with its dashboard card (navigation apps): not released here. */
    sharedDisplay: AppDisplay? = null,
) {
    val context = LocalContext.current
    val ownLauncher = remember(packageName, sharedDisplay) {
        if (sharedDisplay == null) AppLauncher(context) else null
    }
    var startedLocally by remember(packageName) { mutableStateOf(false) }
    val started = sharedDisplay?.started ?: startedLocally

    val backOverride by rememberUpdatedState(onBack)
    DisposableEffect(packageName, sharedDisplay) {
        // Hardware / head-unit Back goes to the launched app, unless the caller takes it.
        val back: () -> Boolean = {
            backOverride?.invoke() ?: run {
                val t = android.os.SystemClock.uptimeMillis()
                if (sharedDisplay != null) {
                    sharedDisplay.key(t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)
                    sharedDisplay.key(t, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)
                    sharedDisplay.hasDisplay
                } else {
                    ownLauncher?.let { launcher ->
                        launcher.key(t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)
                        launcher.key(t, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)
                        launcher.connected
                    } ?: false
                }
            }
        }
        runtime.registerScreenBack(appId, back)
        onDispose {
            runtime.unregisterScreenBack(appId, back)
            // A place that never made it (no launcher) mustn't come back on the next, unrelated open.
            runtime.standaloneViews.remove(packageName)
            // A shared display belongs to the runtime (its dashboard card may show it next): the
            // surface's own detach keeps the app running. One of its own ends with its screen.
            ownLauncher?.release()
        }
    }

    // A destination for a navigation app ("navigate to"), opened on its display once that is up.
    val pendingView = runtime.standaloneViews[packageName]
    LaunchedEffect(started, pendingView) {
        if (!started || pendingView == null) return@LaunchedEffect
        runtime.standaloneViews.remove(packageName)
        withContext(Dispatchers.IO) {
            if (sharedDisplay != null) sharedDisplay.view(pendingView) else ownLauncher?.view(pendingView, packageName)
        }
    }

    // An app allowed while driving (a navigation app) stays on its display: its keyboard goes back
    // to the phone once driving starts, and to the car screen when parked again.
    val keyboardInCar = !runtime.ui.drivingRestricted
    LaunchedEffect(started, keyboardInCar) {
        if (!started) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            if (sharedDisplay != null) sharedDisplay.keyboardInCar(keyboardInCar) else ownLauncher?.keyboardInCar(keyboardInCar)
        }
    }

    Box(modifier.background(Color.Black)) {
        if (!driving) {
            if (sharedDisplay != null) {
                SharedAppSurface(sharedDisplay, runtime, Modifier.fillMaxSize())
            } else if (ownLauncher != null) {
                LaunchedAppSurface(ownLauncher, packageName, runtime.densityDpi, Modifier.fillMaxSize(),
                    start = { surface, w, h ->
                        ownLauncher.keyboardInCar(!runtime.ui.drivingRestricted)
                        ownLauncher.wakeMode(runtime.settings.standaloneWakeMode)
                        ownLauncher.start(surface, w, h, runtime.densityDpi, packageName, keepDisplayAwake = false)
                    },
                    onStarted = { startedLocally = it },
                    // Back from a drive: the app kept running on its display, so it gets the new
                    // surface rather than a restart (start() relaunches it, which would end a video, or
                    // the audio an "audio only" app kept playing through the drive).
                    resumeInstead = { startedLocally && (resumeAfterDrive || audioOnly) },
                    relaunchRequests = runtime.relaunchSignals[packageName] ?: 0)
            }
            // A quiet reminder that this isn't an Android Auto app.
            Text(
                stringResource(R.string.standalone_not_native),
                style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.35f)).padding(horizontal = 12.dp, vertical = 3.dp),
            )
            if (sharedDisplay == null && !started) Placeholder(stringResource(R.string.standalone_starting), loading = true)
        } else {
            if (audioOnly) Placeholder(stringResource(R.string.standalone_audio_only_driving), loading = false, icon = Icons.Rounded.Headphones)
            else Placeholder(stringResource(R.string.standalone_paused_driving), loading = false, icon = Icons.Rounded.PauseCircle)
        }
    }
}

/**
 * A launched app's picture and touches: a [TextureView] whose surface [start] hands to [launcher]
 * (after connecting it, which blocks, so off the main thread), and the car's touches forwarded to
 * the app's display. [onStarted] gets whether it started, on the main thread.
 *
 * The connection can finish after this left the screen (the app closed, or driving began), and
 * after its owner released [launcher]: then nothing is started, or what was started is released
 * again, and [onStarted] isn't called.
 */
@Composable
internal fun LaunchedAppSurface(
    launcher: AppLauncher,
    packageName: String,
    /** The car screen's density, for the display. */
    dpi: Int,
    modifier: Modifier,
    /** Creates the display into the surface (width, height) and launches the app: its id, or -1. */
    start: (Surface, Int, Int) -> Int,
    onStarted: (Boolean) -> Unit,
    /** True to hand a new surface to the app already running on its display instead of starting it again. */
    resumeInstead: () -> Boolean = { false },
    /**
     * Re-pull requests (see CarRuntime.relaunchSignals): re-runs [start] on the current surface
     * when positive. A first open skips this: with nothing started, the surface callback below
     * starts normally.
     */
    relaunchRequests: Int = 0,
) {
    val shown = remember(launcher) { AtomicBoolean(true) }
    DisposableEffect(shown) {
        shown.set(true)
        onDispose { shown.set(false) }
    }
    val latestStart by rememberUpdatedState(start)
    val latestOnStarted by rememberUpdatedState(onStarted)
    val latestDpi by rememberUpdatedState(dpi)
    val latestResumeInstead by rememberUpdatedState(resumeInstead)
    var startedState by remember(launcher) { mutableStateOf(false) }
    val lastSurface = remember(launcher) { AtomicReference<Surface?>(null) }
    val lastSize = remember(launcher) { IntArray(2) }
    // A re-tap while started (its task moved away, or its screen went blank): pull it back by
    // re-running the privileged start on the current surface.
    LaunchedEffect(relaunchRequests) {
        if (relaunchRequests == 0 || !startedState) return@LaunchedEffect
        val surface = lastSurface.get() ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            if (!shown.get()) return@withContext
            val id = latestStart(surface, lastSize[0], lastSize[1])
            Handler(Looper.getMainLooper()).post {
                if (shown.get()) {
                    startedState = id >= 0
                    latestOnStarted(id >= 0)
                }
            }
        }
    }
    androidx.compose.ui.viewinterop.AndroidView(
        factory = { ctx ->
            TextureView(ctx).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                        val surface = Surface(st)
                        lastSurface.set(surface)
                        lastSize[0] = w
                        lastSize[1] = h
                        if (latestResumeInstead()) {
                            launcher.resize(surface, w, h, latestDpi)
                            return
                        }
                        Thread {
                            val id = if (shown.get() && launcher.connect() && shown.get()) latestStart(surface, w, h) else -1
                            if (!shown.get()) {
                                // Gone meanwhile: its owner's release() may have run before this connected or started.
                                launcher.release()
                                return@Thread
                            }
                            Handler(Looper.getMainLooper()).post { if (shown.get()) { startedState = id >= 0; latestOnStarted(id >= 0) } }
                        }.apply { isDaemon = true }.start()
                    }
                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                        val surface = Surface(st)
                        lastSurface.set(surface)
                        lastSize[0] = w
                        lastSize[1] = h
                        launcher.resize(surface, w, h, latestDpi)
                    }
                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean = true
                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                }
            }
        },
        modifier = modifier.pointerInteropFilter { event ->
            // Every pointer in the event (a map can be pinched, not just panned).
            val n = event.pointerCount
            val ids = IntArray(n) { event.getPointerId(it) }
            val xs = FloatArray(n) { event.getX(it) }
            val ys = FloatArray(n) { event.getY(it) }
            launcher.touchPointers(event.downTime, event.eventTime, event.action, ids, xs, ys)
            true
        },
    )
}

/**
 * A launched navigation app's display, as the dashboard card shows it: the same virtual display as
 * its full-screen view ([AppDisplay]), attached to this card's surface. Leaving the card only
 * detaches the surface; leaving the app entirely (see CarRuntime) releases the display.
 *
 * Like a hosted navigation card ([CarAppScreen] compact), the whole card opens the app full screen
 * ([onOpen]) instead of going to the map: the map on the card isn't interactive.
 */
@Composable
internal fun SharedAppSurface(display: AppDisplay, runtime: CarRuntime, modifier: Modifier, onOpen: (() -> Unit)? = null) {
    val shown = remember(display) { AtomicBoolean(true) }
    DisposableEffect(display) {
        shown.set(true)
        onDispose { shown.set(false) }
    }
    val latestDpi by rememberUpdatedState(runtime.densityDpi)
    val latestWakeMode by rememberUpdatedState(runtime.settings.standaloneWakeMode)
    val surfaceRef = remember(display) { AtomicReference<Surface?>(null) }
    val lastSize = remember(display) { IntArray(2) }
    val relaunchRequests = runtime.relaunchSignals[display.packageName] ?: 0
    // A re-tap while started (its task moved away, or its screen went blank): pull it back by
    // re-running the privileged start on the current surface. A first open skips this: with
    // nothing started, the surface callback below starts normally.
    LaunchedEffect(relaunchRequests) {
        if (relaunchRequests == 0 || !display.started) return@LaunchedEffect
        val surface = surfaceRef.get() ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            if (shown.get()) display.relaunch(surface, lastSize[0], lastSize[1], latestDpi, latestWakeMode)
        }
    }
    Box(modifier) {
        androidx.compose.ui.viewinterop.AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                            val surface = Surface(st)
                            surfaceRef.set(surface)
                            lastSize[0] = w
                            lastSize[1] = h
                            Thread {
                                if (shown.get()) display.attach(surface, w, h, latestDpi, latestWakeMode)
                            }.apply { isDaemon = true }.start()
                        }
                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                            val surface = Surface(st)
                            surfaceRef.set(surface)
                            lastSize[0] = w
                            lastSize[1] = h
                            Thread {
                                if (shown.get()) display.attach(surface, w, h, latestDpi, latestWakeMode)
                            }.apply { isDaemon = true }.start()
                        }
                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                            // The display and the app stay; only this surface goes.
                            surfaceRef.getAndSet(null)?.let { display.detach(it) }
                            return true
                        }
                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                    }
                }
            },
            modifier = Modifier.fillMaxSize().pointerInteropFilter { event ->
                val n = event.pointerCount
                val ids = IntArray(n) { event.getPointerId(it) }
                val xs = FloatArray(n) { event.getX(it) }
                val ys = FloatArray(n) { event.getY(it) }
                display.touchPointers(event.downTime, event.eventTime, event.action, ids, xs, ys)
                true
            },
        )
        if (!display.started) Placeholder(stringResource(R.string.standalone_starting), loading = true)
        if (onOpen != null) Box(Modifier.fillMaxSize().carClickable(RectangleShape, onClick = onOpen))
    }
}
