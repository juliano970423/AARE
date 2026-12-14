# SYNC 3 audio acks that fall behind (2018 Kuga)

A 2018 Ford Kuga's SYNC 3 (Panasonic, head unit `MY-18`, protocol 1.3, 800x480) advertises a
**4096-message ack window** on its audio sinks. On one 64-minute drive (2026-12-13, AARE 1.6.0) the
media stream's acks fell behind its data from early on, and the shortfall only became visible when
the window filled: 14.5 minutes later AARE dropped a burst of chunks and the stream ended. The user
heard "the music stopped"; 40 s after a restart the car's whole AA/USB stack stopped reading.

## What the log showed

Every media stream sends at **23.44 messages/s** (2048 samples of 48 kHz stereo, 42.67 ms each), so
the sending side is constant. The acks are what changed. The five media streams of that one AA
connection (20:39:21–21:42:34), with the outstanding count at each STOP:

| stream | start | length | sent | acked | ack rate | outstanding at STOP |
|---|---|---|---|---|---|---|
| 1 | 20:39:27 | 235 s | 5512 | 5503 | 23.40/s | 9 (0.4 s) |
| 2 | 20:43:23 | 515 s | 12072 | 12048 | 23.39/s | 24 (1.0 s) |
| 3 | 20:51:58 | 313 s | 7327 | 7206 | 23.05/s | 121 (5.2 s) |
| 4 | 20:57:11 | 1740 s | 40779 | 40056 | 23.02/s | 723 (30.9 s) |
| 5 | 21:26:12 | 877 s | 20319 | 16219 | **18.48/s** | **4100 (175 s, the window)** |
| control, 22:58 | 465 s | 10900 | 10892 | 23.42/s | 8 (0.3 s) |
| control, 23:06 | 868 s | 20351 | 20346 | 23.43/s | 5 (0.2 s) |

Guidance streams are a different channel and stayed exact: 20 of them through the same drive acked
1:1 (three of them during the bad stream: 113/113, 71/71, 111/111), and video acked 1:1 as well
(640/640 just before the end). The missing acks are the media sink's own.

Stream 5's numbers add up without guessing about the shape of the drift: the stream produced
20561 chunks (20319 sent + 242 dropped) in 877.44 s, and 16219 acks came back. The car acked
18.48/s against 23.44/s produced, a 4.95/s shortfall. The 242 drops are what the app shed once the
window was full, so the window had been full for about 49 s at the end; the shortfall had been
accumulating for the other ~828 s. `longest ack wait` was 265 ms all along: the car never stopped
acking, it just acked fewer messages than it took.

The app only reacts when 4096 messages are outstanding: 4096 × 42.67 ms = **175 s of audio**. At
4.95/s that takes 14.5 minutes. Then `sendPcm` drops every chunk that no ack made room for (242 in
the last ~10 s), and the next silence (a track gap) closes the stream. The connection log said
nothing before the STOP: the drop line is written only when the stream ends.

## After the stream closed

- 21:40:49: the phone's audio had been digitally silent for 3 s, so AARE sent STOP (normal).
- 21:40:52: sound returned, the car granted audio focus, a new stream started.
- 21:41:00: the user pressed the car's next-track key; the track changed at once (playback channel
  and key handling were alive) but **no sound came out** of that fresh stream.
- 21:41:33: the car's last inbound message; the next USB write blocked for 60461 ms; at 21:42:34
  AARE gave up after "head unit silent for 60565 ms". Three reconnects then found the accessory but
  no `VERSION_REQUEST`; only unplugging recovered it.

So by 21:40:52 the car's media audio path was not merely behind: it produced no sound on a new
session. Whether the 4100 outstanding messages were sitting in a real (175 s!) buffer or the car was
under-reporting what it took cannot be told from this log. The 4096 window is not a plausible audio
buffer length, and a car that was 175 s behind would still have played the old queue after the STOP,
which the user did not hear.

## What Android Auto does differently

The installed Android Auto (18.3.665004) has the flow-control shape we lack. From its dex:

```
FrameworkGalFeature__max_audio_buffer_ms
FrameworkGalFeature__target_buffer_after_max_buffer_reached_ms
FrameworkGalFeature__stall_threshold_ms_usb / _wifi
AudioBufferingFeature__media_ackless_mode_minimum_audio_buffers_count
AudioFlowControl__deprecate_wait_for_full_acks
AudioFlowControl__force_flow_control_for_small_max_unacked
```

i.e. it caps audio in **milliseconds**, has a target after the cap is reached, detects a stall in
milliseconds, and switches audio to an **ack-less mode** once enough audio messages are outstanding.
It does not wait for a 4096-message window. Its developer settings also have the ack logging we used
to reason about this: `car_enable_gal_snoop` with `car_gal_snoop_log_media_ack`,
`car_gal_snoop_log_guidance_ack` and `car_gal_snoop_log_video_ack` (tag `CAR.GAL.SNOOP`), and
`car_enable_audio_latency_dump`. All are off by default.

AARE's own ack-less recovery (#82) needs `2 * maxUnacked + 16` messages without an ack: 8208 here,
about 350 s, which a car that keeps acking at 79% never reaches.

## What was tried

`audioWindowMs` (vehicles.json, per car, off by default): after that much sound is outstanding, the
stream stops pacing on the car's acks for the rest of the session and sends unpaced; a new START
paces again. It is the same rule as Android Auto's ack-less audio mode, with a millisecond cap
instead of a window. On this car it was tried at 1000 ms; the stream logs
`the car acknowledged too slowly: 1000 ms outstanding, sending unpaced` as soon as it trips, so the
experiment is visible in the connection log.

Diagnostics added with it, because the old log could not tell a slow car from one that under-reports:

- the STOP line now has `outstanding N (X ms)`, whether the stream went unpaced, and how many acks
  carried a count that differed from their receive times;
- a verbose-log line every 10 s with sent, acks, ack rate, outstanding ms, dropped, and the raw ack
  fields (`counts`, `receive times`, disagreements);
- the first dropped chunk is reported as it happens, with the stream age and outstanding, instead of
  only at STOP;
- the first three acks of each stream are logged with their session id, count and receive-time count;
- the audio Config logs every configuration the car offered.

## Still open

- Is the car really behind, or under-reporting? The new raw-ack line decides it: counts and receive
  times disagreeing by the same fraction as the window drift means it under-reports.
- The official app on the same route with GAL snoop on is the control: if it also sees ~79% acks and
  keeps playing, ack-less is the right answer; if it sees 1:1, something in AARE's stream (config,
  chunking, timestamps) differs.
- Guidance and video never showed the drift. The 16 kHz mono guidance path and 48 kHz stereo media
  path differ, so a car-side resampler/DSP state is a candidate, not the USB link or the phone.
