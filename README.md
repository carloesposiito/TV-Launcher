<p align="center">
  <img src="Extra/Immagini/TVLauncher_Logo.png" alt="TVLauncher" width="120">
</p>

# TVLauncher

**[Italiano](#italiano)** · **[English](#english)**

---

## Italiano

Launcher per Android TV e box Android, scritto in Kotlin con Jetpack Compose. Oltre alla home con orologio, meteo e app, include **TVAirCast**: trasmette lo schermo di una TV (video e audio) alle altre TV con lo stesso launcher e a qualsiasi smartphone o PC tramite il browser.

### Funzionalità principali

- **Home per TV**: orologio e data, meteo a 5 giorni, griglia delle app con navigazione da telecomando.
- **App su misura**: nascondi le app che non ti servono, mostra o nascondi le app per telefono, scegli lo sfondo, i gradi (°C/°F) e l'orologio a 12 o 24 ore.
- **Meteo per la tua città**: ricerca del luogo dalle impostazioni, dati da Open-Meteo, ultimo dato salvato se la rete cade.
- **TVAirCast, trasmetti lo schermo**: ogni TV può trasmettere (Sender) e guardare (Receiver). Si trasmette anche l'app in primo piano, per esempio Kodi, con video H.264 e audio AAC.
- **Ricerca automatica delle TV**: le TV che trasmettono compaiono in una lista con il loro nome. Il nome è modificabile e parte da quello di Android. In alternativa si scrive l'IP.
- **Guarda da smartphone o PC, senza app**: apri `http://IP-DELLA-TV:8767` nel browser.
- **Più spettatori insieme**: fino a 4 TV e browser contemporaneamente. Uno spettatore lento non rallenta gli altri.
- **Stato sempre visibile**: sulla home compare "Trasmettendo su IP:porta" con il numero di spettatori e un pallino rosso che pulsa.
- **Sincronia audio/video regolabile**: sul Receiver le frecce sinistra e destra spostano il ritardo del video a passi di 50 ms. Il valore resta salvato su ogni TV.
- **Aggiornamenti senza perdere le impostazioni**: si installa sopra la versione precedente con `adb install -r`.

### Screenshot

| Home con il tasto TVAirCast | Pagina Trasmissione schermo |
|:---:|:---:|
| ![Home](Extra/Immagini/Screenshots/TVLauncher_Home.png) | ![Trasmissione schermo](Extra/Immagini/Screenshots/TVLauncher_Trasmissione.png) |

| Home mentre si trasmette (1 spettatore) | Pagina durante la trasmissione |
|:---:|:---:|
| ![Home in onda](Extra/Immagini/Screenshots/TVLauncher_Home_InOnda.png) | ![Trasmissione in onda](Extra/Immagini/Screenshots/TVLauncher_Trasmissione_InOnda.png) |

| Cosa vede il Receiver |
|:---:|
| ![Receiver](Extra/Immagini/Screenshots/TVLauncher_Receiver.png) |

### Come si usa TVAirCast

**Trasmettere** (TV che condivide lo schermo)

1. Dalla home apri il tasto **TVAirCast** (accanto a Impostazioni).
2. Controlla il nome della TV nel primo campo, poi scegli **Trasmetti questo schermo → Avvia**.
3. Conferma la richiesta di sistema ("Avvia adesso"). Android la chiede a ogni trasmissione.
4. Premi Home e apri l'app da condividere. Sulla home resta la scritta "Trasmettendo su…".
5. Per fermare, torna in TVAirCast e premi **Ferma**.

**Guardare da un'altra TV** (con TVAirCast installato)

1. Apri **TVAirCast**: sotto "TV che trasmettono ora" compaiono le TV in onda. Scegline una per guardarla.
2. Se la lista è vuota, scrivi l'IP della TV nel campo in basso e premi **Guarda**.
3. Con le frecce sinistra e destra regoli la sincronia dell'audio. **Indietro** chiude.

**Guardare da smartphone o PC**

1. Collega il dispositivo alla stessa rete Wi-Fi.
2. Apri nel browser l'indirizzo mostrato sulla TV, per esempio `http://192.168.1.3:8767`.
3. Tocca **Attiva l'audio**: il browser blocca l'audio automatico. Toccando il video vai a schermo intero.

### Installazione

Scarica l'APK da [`Extra/Build`](Extra/Build) e installalo sulla TV:

```bash
adb connect IP-DELLA-TV:5555
adb install -r "Extra/Build/TVLauncher V1.0.0.0 cast.apk"
# facoltativo: concede subito il permesso audio, usato solo per catturare l'audio delle app
adb shell pm grant it.tvlauncher.home android.permission.RECORD_AUDIO
```

`-r` aggiorna senza cancellare le impostazioni, a patto che l'APK sia firmato con la stessa chiave della versione già installata. Per usarlo come launcher predefinito premi Home sulla TV e scegli TVLauncher.

### Compilare

Servono JDK 17 o superiore (va bene quello di Android Studio) e l'SDK Android.

```bash
cd TVLauncher
./gradlew testDebugUnitTest lintDebug   # test e lint
./gradlew assembleRelease               # APK in app/build/outputs/apk/release/
```

La firma release legge `keystore.properties` e `release.jks`, esclusi dal repository. Senza questi file l'APK release non è firmato.

### Come funziona (in breve)

```
App in primo piano
   │  MediaProjection + AudioPlaybackCapture
   ▼
Codifica H.264 + AAC (una sola volta)
   ▼
CastHub: una coda per ogni spettatore
   ├─ TCP 8765 ── TV con TVAirCast (protocollo a frame, MediaCodec)
   └─ HTTP 8767 ─ browser (fMP4 con Media Source Extensions)

UDP 8766: la TV che trasmette risponde a "chi sta trasmettendo?" con nome e porta
```

| Porta | Protocollo | Uso |
|---|---|---|
| 8765 | TCP | Flusso video e audio verso le altre TV |
| 8766 | UDP | Ricerca delle TV che trasmettono (nome e porta) |
| 8767 | TCP / HTTP | Pagina web e flusso fMP4 per i browser |

Pacchetti principali, in `TVLauncher/app/src/main/java/it/tvlauncher/home/cast/`: `protocol` (frame), `sender` (cattura, codifica, `CastHub`), `receiver` (decodifica e riproduzione), `discovery` (ricerca UDP), `web` (server HTTP e muxer fMP4).

### Note e limiti

- **Nessuna password**: chi è sulla stessa rete e conosce l'indirizzo può guardare lo schermo mentre si trasmette. Usalo solo su una rete di cui ti fidi. La scritta sulla home e il pallino rosso mostrano sempre quando si sta trasmettendo.
- **Contenuti protetti**: le app con DRM o `FLAG_SECURE` mostrano uno schermo nero. Alcune app bloccano anche la cattura dell'audio.
- **Audio**: serve Android 10 o superiore e il permesso `RECORD_AUDIO`. Senza, si trasmette solo il video.
- **Qualità**: 720p a 30 fps e 3 Mbps. Con più spettatori il Wi-Fi del Sender è il limite.
- **Errore al primo avvio** (`0x80001001`): su alcune TV il decoder fallisce alla prima connessione dopo l'avvio. Premendo di nuovo **Guarda** funziona.
- **Android 11 o superiore**: il launcher dichiara `<queries>` nel manifest, altrimenti non vedrebbe le altre app installate.
- Le TV Android senza la schermata di consenso della cattura schermo non possono trasmettere. Possono comunque guardare.

---

## English

An Android TV and Android box launcher written in Kotlin with Jetpack Compose. Besides the home screen with clock, weather and apps, it includes **TVAirCast**: it streams one TV's screen (video and audio) to the other TVs running the same launcher, and to any phone or PC through the browser.

### Key features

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

### Screenshots

| Home with the TVAirCast button | Screen sharing page |
|:---:|:---:|
| ![Home](Extra/Immagini/Screenshots/TVLauncher_Home.png) | ![Screen sharing](Extra/Immagini/Screenshots/TVLauncher_Trasmissione.png) |

| Home while sharing (1 viewer) | Page while sharing |
|:---:|:---:|
| ![Home on air](Extra/Immagini/Screenshots/TVLauncher_Home_InOnda.png) | ![Sharing on air](Extra/Immagini/Screenshots/TVLauncher_Trasmissione_InOnda.png) |

| What the Receiver sees |
|:---:|
| ![Receiver](Extra/Immagini/Screenshots/TVLauncher_Receiver.png) |

*The interface text is in Italian.*

### Using TVAirCast

**Share** (the TV whose screen you want to share)

1. On the home screen open the **TVAirCast** button (next to Settings).
2. Check the TV name in the first field, then choose **Trasmetti questo schermo → Avvia** (share this screen → start).
3. Accept the system prompt ("Avvia adesso"). Android asks every time you start.
4. Press Home and open the app you want to share. The home screen keeps showing "Trasmettendo su…".
5. To stop, go back to TVAirCast and press **Ferma** (stop).

**Watch from another TV** (with TVAirCast installed)

1. Open **TVAirCast**: the TVs on air appear under "TV che trasmettono ora". Pick one to watch it.
2. If the list is empty, type the TV's IP in the bottom field and press **Guarda** (watch).
3. Use the left and right arrows to tune the audio sync. **Back** closes the viewer.

**Watch from a phone or PC**

1. Connect the device to the same Wi-Fi network.
2. Open the address shown on the TV in the browser, for example `http://192.168.1.3:8767`.
3. Tap **Attiva l'audio** (turn on audio): browsers block autoplay sound. Tap the video for full screen.

### Installation

Get the APK from [`Extra/Build`](Extra/Build) and install it on the TV:

```bash
adb connect TV-IP:5555
adb install -r "Extra/Build/TVLauncher V1.0.0.0 cast.apk"
# optional: grants the audio permission up front, used only to capture app audio
adb shell pm grant it.tvlauncher.home android.permission.RECORD_AUDIO
```

`-r` updates without wiping settings, as long as the APK is signed with the same key as the installed version. To make it the default launcher, press Home on the TV and choose TVLauncher.

### Building

You need JDK 17 or newer (the one bundled with Android Studio works) and the Android SDK.

```bash
cd TVLauncher
./gradlew testDebugUnitTest lintDebug   # tests and lint
./gradlew assembleRelease               # APK in app/build/outputs/apk/release/
```

The release signing reads `keystore.properties` and `release.jks`, both excluded from the repository. Without them the release APK is unsigned.

### How it works (in short)

```
App in front
   │  MediaProjection + AudioPlaybackCapture
   ▼
H.264 + AAC encoding (once)
   ▼
CastHub: one queue per viewer
   ├─ TCP 8765 ── TVs running TVAirCast (framed protocol, MediaCodec)
   └─ HTTP 8767 ─ browsers (fMP4 with Media Source Extensions)

UDP 8766: the sharing TV answers "who is sharing?" with its name and port
```

| Port | Protocol | Use |
|---|---|---|
| 8765 | TCP | Video and audio stream to other TVs |
| 8766 | UDP | Discovery of the TVs that are sharing (name and port) |
| 8767 | TCP / HTTP | Web page and fMP4 stream for browsers |

Main packages, under `TVLauncher/app/src/main/java/it/tvlauncher/home/cast/`: `protocol` (frames), `sender` (capture, encoding, `CastHub`), `receiver` (decoding and playback), `discovery` (UDP discovery), `web` (HTTP server and fMP4 muxer).

### Notes and limits

- **No password**: anyone on the same network who knows the address can watch your screen while you share. Use it only on a network you trust. The home screen text and the red dot always show when you are sharing.
- **Protected content**: apps that use DRM or `FLAG_SECURE` show a black screen. Some apps also block audio capture.
- **Audio**: needs Android 10 or newer and the `RECORD_AUDIO` permission. Without them only video is shared.
- **Quality**: 720p at 30 fps and 3 Mbps. With several viewers the Sender's Wi-Fi is the limit.
- **First-connection error** (`0x80001001`): on some TVs the decoder fails on the first connection after launch. Pressing **Guarda** again works.
- **Android 11 or newer**: the launcher declares `<queries>` in its manifest, otherwise it could not see the other installed apps.
- Android TVs without the screen-capture consent dialog cannot share. They can still watch.
