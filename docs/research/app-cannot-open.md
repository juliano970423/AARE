# Car apps that never start: "its service couldn't be bound" (Pixel 9, Android 17)

**Status:** observed, root cause not known yet. Tracked separately: it matters less than the
navigation/launch work.

## What happens

In a car session (the DHU shows it too), some apps in the app list never open. The car screen says
they couldn't be started, and the connection log repeats, for each try:

```
car apps: com.waze didn't start: its service couldn't be bound
car apps: com.here.app.maps didn't start: its service couldn't be bound
```

The same apps fail the same way in **Google's own Android Auto on this phone** (per the owner), so
at least part of it is not AARE.

## What was checked on the device

- `com.waze` 5.28.5.0 and `com.here.app.maps` 4.22.110, both from Play (`installerPackageName=com.android.vending`),
  arm64, installed, enabled, not stopped, not suspended, `User 0`.
- Waze's car service (`com.waze/.car_lib.WazeCarAppService`) is `android:exported="true"` with no
  `android:permission`, and declares `androidx.car.app.CarAppService` with the NAVIGATION category
  (checked in the APK's manifest with aapt2).
- No component of Waze that matters is disabled (`disabledComponents` lists only a calendar receiver
  and a WorkManager receiver).
- AARE's failure path is `Context.bindService(...) == false`, with **no exception**: the
  `runCatching` around it would have logged one (it only goes to logcat, not the connection log).

So `bindService` returns false silently for an exported, unpermissioned car service.

## What to log next (not done yet)

In `CarAppConnection.connect()`, on the false path, add to the diagnostic log:

- the component bound, the flags used, and `PackageManager.resolveService(bindIntent, 0)` (found?
  which component? disabled?);
- a retry with plain `BIND_AUTO_CREATE` (without `BIND_ALLOW_ACTIVITY_STARTS` / `BIND_IMPORTANT`)
  to see whether the flag combination is what this OS build rejects;
- any exception, even when `bindService` returns false (some failures only show in the system log:
  `adb logcat | grep -i "Unable to start service\|bind"` around the attempt).

Then reproduce from the car (or the DHU, which shows the same list) and compare with Google's
Android Auto on the same phone: if the system log shows the same refusal there, this is an app/OS
problem AARE can only report more clearly.
