# SYNC 3: pressing Android Auto after "Exit to car" doesn't bring AARE back

**Car:** 2017 Ford Kuga TDCi, SYNC 3 (Panasonic, head unit model `SYNC 3.0`, protocol 1.3), USB.
**Phone:** Pixel 9, Android 17, AARE release build.

**Status:** observed, not fixed yet. Deferred: it matters less than the projected-app issues.

## What happens

1. Plug in: AARE connects, projects to the car (`car: SYNC Ford Kuga 2018`, 800x480, H.264).
2. Press AARE's **Exit to car** (the app list entry): AARE asks the head unit for native focus.
3. The head unit answers `NATIVE` and shows its own UI; AARE suspends the encoder, keeps the session.
4. Press **Android Auto** on the SYNC 3 home screen: the car shows no reaction; AARE does not
   come back. A replug is needed.

## The log (connection log, on the phone)

```
14:15:41  asking the car for its own screen
14:15:41  video focus: car answers NATIVE
14:15:41  video focus: native
14:16:51  car key KEYCODE_HOME     (×5, the driver getting back to the car's home)
14:16:56  car key 65537
14:17:02  disconnected: read failed
14:17:12  USB: head unit not back after 10020 ms
```

After `14:17:12` there is no `connecting usb` line at all, even when Android Auto is pressed again:
AARE is never woken for a new session.

## What it means

- The session does not stay up on this car: SYNC 3 closes the AAP link when it returns to its own UI
  (`read failed`), rather than only taking native focus.
- AARE's USB reattach path (`UsbReattach`) looks for the accessory for 10 s and then gives up
  (`GIVE_UP_MS = 10_000`); after that nothing re-arms if the head unit re-enters Android Auto on the
  same physical link without a fresh `USB_ACCESSORY_ATTACHED`.
- Whether SYNC 3 re-attaches the accessory (and Android delivers `USB_ACCESSORY_ATTACHED` to
  `UsbAccessoryActivity`) is unknown: neither path logs anything today. Windows/DHU sessions are
  unaffected (their session stays up; the current "stopped, no focus" reports in logcat are the DHU,
  not the car).

## Next steps (when picked up)

1. Add diagnostics: log every `USB_ACCESSORY_ATTACHED` the app receives (accessory identity,
   permission, whether the extra parsed), and the `present/permitted` transitions in
   `ProjectionService.awaitUsbHeadUnit`, plus what `usb.accessoryList` still lists on give-up.
2. Reproduce on the car with that build: plug in → Exit to car → HOME presses → press Android Auto →
   copy the connection log.
3. Fix depends on what the log shows:
   - attach arrives but no session → fix `UsbAccessoryActivity`/permission/`openUsb` (the second
     attach is silently dropped today when the extra or the permission is missing);
   - no attach at all → keep the accessory open after the AAP session ends (wait for the head unit's
     next version request on the same fd) instead of closing it and giving up after 10 s.
4. Cover the chosen path with a unit test (the `UsbReattach` step function is already pure).
