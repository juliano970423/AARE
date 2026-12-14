# SYNC 3: pressing Android Auto after "Exit to car" doesn't bring AARE back

**Car:** 2017 Ford Kuga TDCi, SYNC 3 (Panasonic, head unit model `SYNC 3.0`, protocol 1.3), USB.
**Phone:** Pixel 9, Android 17, AARE release build.

**Status:** fixed behind the per-car `focusOnAppKey` quirk (off by default). Reported on this one
unit; other SYNC 3 cars work without it (a 2018 EcoSport on 3.4, a 2022 Mustang), so nothing sets it
built in. Awaiting a test on the car.

## What happens

1. Plug in: AARE connects, projects to the car (`car: SYNC Ford Kuga 2018`, 800x480, H.264).
2. Press AARE's **Exit to car** (the app list entry), or hold **Home**: AARE asks the head unit
   for native focus.
3. The head unit answers `NATIVE` and shows its own UI; AARE suspends the encoder and stops the
   video stream, but the session stays up (`stopped, no focus`) and keys keep arriving.
4. Press **Android Auto** on the SYNC 3 screen, or press **DISC** a second time, or press **Map**:
   the car sends a key, AARE acts on it on the phone, but never asks for the projection back, so the
   car screen stays on SYNC's own UI. A replug used to be the only way back.

## The car's buttons, as they reach AARE

From the connection log of a 12/12 session:

```
23:39:34  asking the car for its own screen
23:39:34  video focus: car answers NATIVE
23:39:34  tx video STOP
23:39:35  car key KEYCODE_HOME      (DISC, screen back on)
23:39:36  car key KEYCODE_HOME
23:39:48  car key KEYCODE_HOME      (Android Auto)
23:39:50  car key 65538             (Map)
```

`65538` is the protocol's `KEYCODE_NAVIGATION` (`KeyCode.proto`); `65537` is `KEYCODE_MEDIA`,
`65539` `KEYCODE_RADIO` and `65540` `KEYCODE_TEL`. AARE already routes them (media app, nav app,
back to the car's own source, phone app). The missing part was only the screen: the keys arrived
while the car had the projection stopped, so nothing they did could be seen.

## Why AARE did nothing

- `CarSession.onKey` acted on the keys as on the car screen's own buttons, whatever the focus: Home
  went to the dashboard, Map opened the navigation app, both behind SYNC's own UI.
- `exitToCar()` stops `startFocusAsk` and its retry, and SYNC 3 never sends a focus request of its
  own when Android Auto is chosen: its entry sends `KEYCODE_HOME` and expects the phone to take the
  screen. So after step 3 nothing ever asked for the projection back.

## Fix

`CarSession.onKey`: with the car's `focusOnAppKey` quirk on, while the car shows its own screen
(`VideoChannel.focused == false`), a key that opens a phone screen (Home, and the Media/Navigation/
Phone keys; `opensCarScreen`) first asks the car for the projection (`requestProjectedFocus`), at
most once a second, then does what it always did. The Radio key stays "the car's own source" and
never takes the screen. A Home hold that exits to the car doesn't ask on its up
(`LongPressKey.held`), so the exit stays put.

It is a per-car quirk because only this unit is known to need it, and on a car that forwards its own
UI's keys it would take the screen back when the driver didn't ask. Turn it on for the car in
*Advanced > Car quirks* ("App keys bring the screen back"), or in `vehicles.json` with
`{"focusOnAppKey": true}`. No built-in rule sets it.

The log line is `video focus: KEYCODE_HOME, asking the car for its screen` (or the numeric code for
the car's own keys).

The existing `focusOnMediaKey` quirk (Mazda 6, #477) shares the same ask, so the media key can
never ask twice.

## How to check on the car

0. Connect once, then *Advanced > Car quirks >* this car *> App keys bring the screen back > On*.
1. Plug in, project, press **Exit to car**.
2. Press **Android Auto** (or **DISC** again, or **Map**): AARE's screen should come back, and the
   log should show the ask.
3. Map should land on the navigation app, Media on the media app.
4. Hold **Home** to exit again, and check the hold itself doesn't bounce back to AARE.
