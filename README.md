# TV Launcher

[🇮🇹 Italiano](README.it.md) · 🇬🇧 English

**An Android TV launcher with TVAirCast built in: share one TV's screen, with sound, to the other TVs on your network and to any phone or PC browser.**

The stock launcher of a cheap Android TV box is a grid of icons. This project replaces it with a clean home screen (clock, weather,
apps, all driven by the remote) and adds a screen-sharing feature that needs no cloud, no account and no extra hardware. Every TV
running it can share its screen and watch the others. A phone only needs a browser. Everything is written in Kotlin with
Jetpack Compose, and the streaming uses nothing but the Android framework: no third-party libraries.

![Home with the TVAirCast button](Extra/Immagini/Screenshots/TVLauncher_Home.png)

## Key features

- **TV home screen**: clock and date, 5-day weather, app grid you can drive with a remote control.
- **Made to measure**: hide the apps you do not need, show or hide phone-style apps, pick a wallpaper, °C/°F and a 12 or 24-hour clock.
- **Weather for your town**: place search in the settings, data from Open-Meteo, last saved data when the network drops.
- **TVAirCast, share your screen**: every TV can be a Sender and a Receiver. The app in front is shared too, for example Kodi, with H.264 video and AAC audio.
- **Automatic TV discovery**: TVs that are sharing show up in a list under their own name. The name is editable and starts from the Android device name. You can also type an IP.
- **Watch from a phone or PC, no app needed**: open `http://TV-IP:8767` in the browser.
- **Several viewers at once**: up to 4 TVs and browsers together. A slow viewer does not slow the others down.
- **Always visible status**: the home screen shows "Trasmettendo su IP:port" with the viewer count and a slowly pulsing red dot.
- **Adjustable audio/video sync**: on the Receiver, the left and right arrows move the video delay in 50 ms steps. The value is saved on each TV.
- **Updates keep your settings**: install over the previous version with `adb install -r`.

## The home screen

Clock and weather on the left, apps on the right. The last two tiles are always **TVAirCast** and **Settings**.

| Not sharing | Sharing, one viewer |
|---|---|
| ![Home](Extra/Immagini/Screenshots/TVLauncher_Home.png) | ![Home on air](Extra/Immagini/Screenshots/TVLauncher_Home_InOnda.png) |

- **Clock and date**, 24-hour or 12-hour.
- **Weather** for the town you pick: current temperature, today's minimum and maximum, and the next four days. If the network is down it shows
  the last data it saved, marked as old.
- **App grid** with every app that has a TV or phone launcher entry, in alphabetical order. The focus highlight is made for a remote control.
- **IP address** of the TV under the weather (with the ADB port when ADB over TCP is on).
- **Sharing status** under the IP while the TV is sharing: a pulsing red dot, "Trasmettendo su 192.168.1.3:8767" and the number of viewers.
  The same red dot sits on the TVAirCast tile.

The app interface is in Italian.

## TVAirCast

The **TVAirCast** tile opens the screen sharing page. Every TV that has the launcher can both share and watch.

![Screen sharing page](Extra/Immagini/Screenshots/TVLauncher_Trasmissione.png)

### Share this screen

1. Check the **TV name** in the first field. It starts from the Android device name and you can change it. It is what other TVs see in their list.
2. Choose **Trasmetti questo schermo → Avvia** (share this screen → start) and accept the system prompt. Android asks every time you start.
3. Press Home and open the app you want to share. The home screen keeps showing that you are on air.
4. To stop, go back to TVAirCast and press **Ferma** (stop).

### Watch from another TV

- **From the list**: under "TV che trasmettono ora" (TVs sharing now) you see every TV on the network that is sharing, under its own name.
  The list refreshes by itself. Pick one to watch it full screen.
- **By IP**: if the list is empty (for example the router isolates Wi-Fi clients), type the TV's IP in the bottom field and press **Guarda** (watch).
  The last IP is remembered.
- **Sync**: the left and right arrows tune the video delay in 50 ms steps, from 0 to 1 s, so the picture lines up with the sound.
  The value is saved on each TV. **Back** closes the viewer.

![Sharing page while on air](Extra/Immagini/Screenshots/TVLauncher_Trasmissione_InOnda.png)

### Watch from a phone or PC

Connect the device to the same Wi-Fi and open the address shown on the TV, for example `http://192.168.1.3:8767`.
The page plays video and audio with nothing to install. Browsers block autoplay sound, so tap **Attiva l'audio** (turn on audio) once.
Tap the video for full screen. The page stays close to the live edge: if the browser falls behind, it jumps forward.

What the Receiver shows (here from an emulator watching a real TV):

![Receiver](Extra/Immagini/Screenshots/TVLauncher_Receiver.png)

## Under the hood

**Capture without root.** `MediaProjection` mirrors the screen to a `VirtualDisplay` that feeds a `MediaCodec` H.264 encoder directly
(720p, 30 fps, 3 Mbps). `AudioPlaybackCapture` takes the sound the apps play, not the microphone, and an AAC-LC encoder (48 kHz stereo,
128 kbps) packs it. Both are encoded once, whoever is watching. Audio needs Android 10 or newer.

**One stream, many viewers.** `CastHub` hands every encoded frame to a `Viewer` per connection. Each viewer has its own bounded queue
(`ClientQueue`) and its own writer thread, so the encoder never waits for the network. When a slow viewer falls behind, its backlog is dropped, a keyframe
is requested and it rejoins from there: a phone on a weak Wi-Fi link cannot stall the TV.

**Two ways to watch.** TVs use a small framed protocol over TCP (`[type][flags][pts][length][payload]`, big endian) and decode with
`MediaCodec` straight onto a `SurfaceView`. Browsers get fragmented MP4 over a never-ending HTTP response: `Fmp4Muxer` writes the init
segment (`avcC`, `esds`) and one `moof`+`mdat` per frame, and the page feeds it to Media Source Extensions. WebCodecs would be simpler, but
browsers only enable it on HTTPS, and a TV on a home network has no certificate. Audio and video share one monotonic clock, so the browser keeps them in sync by itself.

**Sync on the TV.** The Receiver shows each video frame as soon as it is decoded, and audio takes a longer path (queue, AAC decoder, `AudioTrack`).
The video frames therefore wait in a small queue for the delay you set, so picture and sound meet.

**Finding the TVs.** While a TV shares, it listens on UDP 8766. A Receiver sends a broadcast query (twice per scan, to `255.255.255.255` and to the subnet
broadcast) and every sharing TV answers directly with its name and video port. `PeerList` keeps a TV in the list for a few seconds after
its last answer so a lost packet does not make it blink. The reply format is strict: wrong magic bytes, version or port are ignored.

**Android 11 or newer.** An app can only see the others if it asks. The manifest declares the TV and phone launcher intents in `<queries>`,
otherwise the home would show only a few apps.

**Tested.** The parts with no Android dependencies are plain classes with JUnit tests: frame protocol, discovery packets, subnet broadcast,
fMP4 muxer (box structure, offsets, durations, audio continuity), viewer queue (keyframe wait, overflow), status text, device name,
video delay limits, app ordering, weather parser and device address.

| Port | Protocol | Use |
|---|---|---|
| 8765 | TCP | Video and audio stream to other TVs |
| 8766 | UDP | Discovery of the TVs that are sharing (name and port) |
| 8767 | TCP / HTTP | Web page and fMP4 stream for browsers |

## Project layout

```
TVLauncher/
  app/src/main/
    assets/cast_viewer.html          the page browsers open
    java/it/tvlauncher/home/
      MainActivity.kt                home activity, screen-capture consent, permissions
      HomeViewModel.kt               apps, weather, address, settings state
      cast/
        Cast.kt, CastStatus.kt       ports, quality, "sharing" state, status text
        DeviceName.kt                default TV name from Android
        protocol/                    frames, reader and writer, hello message
        sender/                      CaptureService, AudioCapture, CastHub and its viewers
        receiver/                    CastPlayerActivity, CastPlayer, AudioPlayer
        discovery/                   UDP packets, responder, scanner, peer list
        web/                         HTTP server and fMP4 muxer
      data/                          app list, ordering, settings store
      network/                       device address
      weather/                       Open-Meteo client and parser
      ui/                            HomeScreen, SettingsScreen, LauncherRoot, status indicator
  app/src/test/                      JUnit tests
Extra/
  Build/                             compiled APKs
  Immagini/                          logo and screenshots
```

## Build and install

You need JDK 17 or later and the Android SDK (minSdk 26, targetSdk 34).

1. Open the `TVLauncher` folder in Android Studio, or from the command line:
   ```bash
   cd TVLauncher
   ./gradlew testDebugUnitTest lintDebug
   ./gradlew assembleRelease
   ```
2. The release APK is at `TVLauncher/app/build/outputs/apk/release/app-release.apk`; a ready-made copy is in
   [`Extra/Build`](Extra/Build). Release signing reads `keystore.properties` and `release.jks`, both left out of the repository:
   without them the APK is unsigned.
3. Install it on the TV:
   ```bash
   adb connect TV-IP:5555
   adb install -r "Extra/Build/TV Launcher V1.0.0.0 cast.apk"
   # optional: grants the audio permission up front, used only to capture app audio
   adb shell pm grant it.tvlauncher.home android.permission.RECORD_AUDIO
   ```
   `-r` updates without wiping the settings, as long as the APK is signed with the same key as the installed one.
4. Press Home on the TV and choose **TV Launcher** → "Always". The original launcher stays installed.

## Settings

From the home screen, the **Impostazioni** tile (Settings). The **TVAirCast** tile opens the sharing page directly, and the same page is also reachable from the settings.

- **Luogo del meteo** (weather place): search a town by name.
- **Temperatura**: °C or °F. **Orologio**: 12 or 24 hours. **Sfondo**: wallpaper.
- **App visibili**: hide or show each app. **App per telefono**: show or hide apps that have no TV launcher entry.
- **Trasmissione schermo** (screen sharing): TV name, start and stop, TVs sharing now, manual IP.
- **Impostazioni di sistema**: shortcut to the Android settings (network, sound, screen).

## Status

A personal project, in use on a couple of TVs and a box. The home, the sharing and the browser page work, but a few things are worth knowing:

- **No password.** Anyone on the same network who knows the address can watch while you share. Use it only on a network you trust.
  The red dot and the text on the home screen always show when you are on air.
- **Protected content.** Apps that use DRM or `FLAG_SECURE` show a black screen, and some apps block audio capture.
- **Audio** needs Android 10 or newer and the `RECORD_AUDIO` permission. Without them only video is shared.
- **Quality** is fixed at 720p, 30 fps, 3 Mbps. With several viewers the Sender's Wi-Fi is the limit.
- **First connection error** (`0x80001001`): on some TVs the hardware decoder fails on the first connection after launch. Pressing **Guarda** again works.
- **Screen capture consent**: Android asks every time you start, and a TV without that dialog cannot share. It can still watch.
- **Browser sync**: audio and video are stamped on the same clock so the browser can line them up, but the offset has not been measured.
