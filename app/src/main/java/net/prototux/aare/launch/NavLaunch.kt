package net.prototux.aare.launch

import android.content.Context

/**
 * One launched navigation app's display, owned by the runtime and shared by every car screen that
 * shows the app (its dashboard card, its full screen, a split pane): the app starts once, and each
 * new surface is handed to the running display, so moving between screens keeps its route.
 *
 * The screens read [model] and make their calls through [session]; [reentry] starts the app again
 * on the picture it has, for tapping an already-open app whose task moved away (or whose screen
 * went blank). Owned by the runtime, so it outlives either screen: released when the app is no
 * longer allowed on the car screen, or the runtime stops. Main thread.
 */
internal class NavLaunch(
    context: Context,
    val packageName: String,
    /** The driver is told when a place sent to the app was not opened. */
    onDestinationLost: () -> Unit = {},
) {
    val model = LaunchModel()

    val session: LaunchSession = LaunchSession.open(
        context,
        AppLauncher.appKey(packageName),
        packageName,
        model::send,
        onHelperDied = { model.send(LaunchEvent.HelperDied) },
        onDestinationLost = onDestinationLost,
    )

    /** Starts the app again on the picture it has (see [LaunchSession.reentry]). */
    fun reentry(start: (LaunchHelper, Picture) -> Int, onStarted: (Boolean) -> Unit = {}) =
        session.reentry(start, onStarted)

    /** Tears the display down for good (the app left the car screen, or the runtime stopped). */
    fun release() = session.release()
}
