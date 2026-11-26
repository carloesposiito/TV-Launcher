# TV Launcher

🇮🇹 Italiano · [🇬🇧 English](README.md)

**Un launcher per Android TV con TVAirCast integrato: condividi lo schermo di una TV, con l'audio, alle altre TV della rete e a qualsiasi browser di smartphone o PC.**

Il launcher di fabbrica di un box Android economico è una griglia di icone. Questo progetto lo sostituisce con una home pulita (orologio,
meteo, app, tutto pilotabile dal telecomando) e aggiunge la condivisione dello schermo, senza cloud, senza account e senza hardware in più.
Ogni TV con il launcher può condividere il proprio schermo e guardare quello delle altre. Allo smartphone basta un browser. Tutto è scritto in Kotlin con
Jetpack Compose, e la trasmissione usa solo il framework Android: nessuna libreria di terze parti.

![Home con il tasto TVAirCast](Extra/Immagini/Screenshots/TVLauncher_Home.png)

## Funzionalità principali

- **Home per TV**: orologio e data, meteo a 5 giorni, griglia delle app con navigazione da telecomando.
- **App su misura**: nascondi le app che non ti servono, mostra o nascondi le app per telefono, scegli lo sfondo, i gradi (°C/°F) e l'orologio a 12 o 24 ore.
- **Meteo per la tua città**: ricerca del luogo dalle impostazioni, dati da Open-Meteo, ultimo dato salvato se la rete cade.
- **TVAirCast, trasmetti lo schermo**: ogni TV può trasmettere (Sender) e guardare (Receiver). Si condivide anche l'app in primo piano, per esempio Kodi, con video H.264 e audio AAC.
- **Ricerca automatica delle TV**: le TV che trasmettono compaiono in una lista con il loro nome. Il nome è modificabile e parte da quello di Android. In alternativa si scrive l'IP.
- **Guarda da smartphone o PC, senza app**: apri `http://IP-DELLA-TV:8767` nel browser.
- **Più spettatori insieme**: fino a 4 TV e browser contemporaneamente. Uno spettatore lento non rallenta gli altri.
- **Stato sempre visibile**: sulla home compare "Trasmettendo su IP:porta" con il numero di spettatori e un pallino rosso che pulsa piano.
- **Sincronia audio/video regolabile**: sul Receiver le frecce sinistra e destra spostano il ritardo del video a passi di 50 ms. Il valore resta salvato su ogni TV.
- **Aggiornamenti senza perdere le impostazioni**: si installa sopra la versione precedente con `adb install -r`.

## La home

Orologio e meteo a sinistra, app a destra. Le ultime due caselle sono sempre **TVAirCast** e **Impostazioni**.

| Non si trasmette | Si trasmette, uno spettatore |
|---|---|
| ![Home](Extra/Immagini/Screenshots/TVLauncher_Home.png) | ![Home in onda](Extra/Immagini/Screenshots/TVLauncher_Home_InOnda.png) |

- **Orologio e data**, a 24 o a 12 ore.
- **Meteo** per la città scelta: temperatura attuale, minima e massima di oggi, e i quattro giorni successivi. Se la rete cade mostra
  l'ultimo dato salvato, segnato come vecchio.
- **Griglia delle app** con tutte le app che hanno un ingresso per TV o per telefono, in ordine alfabetico. L'evidenziazione del focus è pensata per il telecomando.
- **Indirizzo IP** della TV sotto il meteo (con la porta ADB quando l'ADB via TCP è attivo).
- **Stato della trasmissione** sotto l'IP mentre la TV condivide: un pallino rosso che pulsa, "Trasmettendo su 192.168.1.3:8767" e il numero di spettatori.
  Lo stesso pallino compare sulla casella TVAirCast.

L'interfaccia dell'app è in italiano.

## TVAirCast

La casella **TVAirCast** apre la pagina della condivisione. Ogni TV con il launcher può sia trasmettere sia guardare.

![Pagina Trasmissione schermo](Extra/Immagini/Screenshots/TVLauncher_Trasmissione.png)

### Trasmettere questo schermo

1. Controlla il **nome della TV** nel primo campo. Parte dal nome del dispositivo Android e si può cambiare. È il nome che le altre TV vedono nella lista.
2. Scegli **Trasmetti questo schermo → Avvia** e conferma la richiesta di sistema. Android la chiede a ogni avvio.
3. Premi Home e apri l'app da condividere. La home continua a mostrare che sei in onda.
4. Per fermare, torna in TVAirCast e premi **Ferma**.

### Guardare da un'altra TV

- **Dalla lista**: sotto "TV che trasmettono ora" compaiono tutte le TV della rete che stanno trasmettendo, con il loro nome.
  La lista si aggiorna da sola. Scegline una per guardarla a schermo intero.
- **Con l'IP**: se la lista è vuota (per esempio perché il router isola i client Wi-Fi), scrivi l'IP della TV nel campo in basso e premi **Guarda**.
  L'ultimo IP viene ricordato.
- **Sincronia**: le frecce sinistra e destra regolano il ritardo del video a passi di 50 ms, da 0 a 1 s, così l'immagine coincide con il suono.
  Il valore resta salvato su ogni TV. **Indietro** chiude.

![Pagina di trasmissione in onda](Extra/Immagini/Screenshots/TVLauncher_Trasmissione_InOnda.png)

### Guardare da smartphone o PC

Collega il dispositivo alla stessa rete Wi-Fi e apri l'indirizzo mostrato sulla TV, per esempio `http://192.168.1.3:8767`.
La pagina riproduce video e audio senza installare niente. I browser bloccano l'audio automatico, quindi tocca una volta **Attiva l'audio**.
Tocca il video per andare a schermo intero. La pagina resta vicina al live: se il browser resta indietro, salta in avanti.

Cosa mostra il Receiver (qui da un emulatore che guarda una TV vera):

![Receiver](Extra/Immagini/Screenshots/TVLauncher_Receiver.png)

## Sotto il cofano

**Cattura senza root.** `MediaProjection` specchia lo schermo su un `VirtualDisplay` che alimenta direttamente un encoder H.264 `MediaCodec`
(720p, 30 fps, 3 Mbps). `AudioPlaybackCapture` prende il suono che riproducono le app, non il microfono, e un encoder AAC-LC (48 kHz stereo,
128 kbps) lo comprime. Entrambi sono codificati una sola volta, chiunque guardi. L'audio richiede Android 10 o superiore.

**Un flusso, tanti spettatori.** `CastHub` passa ogni frame codificato a un `Viewer` per connessione. Ogni spettatore ha la sua coda limitata
(`ClientQueue`) e il suo thread di scrittura, quindi il codificatore non aspetta mai la rete. Quando uno spettatore lento resta indietro, la sua coda viene scartata, si
chiede un keyframe e riparte da lì: un telefono con Wi-Fi debole non può bloccare la TV.

**Due modi di guardare.** Le TV usano un piccolo protocollo a frame su TCP (`[tipo][flag][pts][lunghezza][dati]`, big endian) e decodificano con
`MediaCodec` direttamente su una `SurfaceView`. I browser ricevono MP4 frammentato dentro una risposta HTTP senza fine: `Fmp4Muxer` scrive l'init
segment (`avcC`, `esds`) e un `moof`+`mdat` per frame, e la pagina li passa a Media Source Extensions. WebCodecs sarebbe più semplice, ma
i browser lo abilitano solo su HTTPS, e una TV in una rete di casa non ha un certificato. Audio e video usano lo stesso orologio monotono, quindi il browser li tiene allineati da solo.

**Sincronia sulla TV.** Il Receiver mostra ogni frame video appena decodificato, mentre l'audio fa un percorso più lungo (coda, decoder AAC, `AudioTrack`).
I frame video aspettano quindi in una piccola coda per il ritardo che imposti, così immagine e suono si incontrano.

**Trovare le TV.** Mentre una TV trasmette, ascolta sulla UDP 8766. Un Receiver manda una richiesta in broadcast (due volte per ricerca, verso `255.255.255.255` e verso il broadcast
della sottorete) e ogni TV che trasmette risponde direttamente con il suo nome e la porta video. `PeerList` tiene una TV in lista per qualche secondo dopo
l'ultima risposta, così un pacchetto perso non la fa lampeggiare. Il formato della risposta è rigido: magic byte, versione o porta sbagliati vengono ignorati.

**Android 11 o superiore.** Un'app vede le altre solo se lo chiede. Il manifest dichiara gli intent dei launcher TV e telefono in `<queries>`,
altrimenti la home mostrerebbe poche app.

**Testato.** Le parti senza dipendenze Android sono classi semplici con test JUnit: protocollo a frame, pacchetti di ricerca, broadcast della sottorete,
muxer fMP4 (struttura dei box, offset, durate, continuità dell'audio), coda degli spettatori (attesa del keyframe, overflow), testo di stato, nome del dispositivo,
limiti del ritardo video, ordinamento delle app, parser del meteo e indirizzo del dispositivo.

| Porta | Protocollo | Uso |
|---|---|---|
| 8765 | TCP | Flusso video e audio verso le altre TV |
| 8766 | UDP | Ricerca delle TV che trasmettono (nome e porta) |
| 8767 | TCP / HTTP | Pagina web e flusso fMP4 per i browser |

## Struttura del progetto

```
TVLauncher/
  app/src/main/
    assets/cast_viewer.html          la pagina che aprono i browser
    java/it/tvlauncher/home/
      MainActivity.kt                activity della home, consenso alla cattura, permessi
      HomeViewModel.kt               app, meteo, indirizzo, stato delle impostazioni
      cast/
        Cast.kt, CastStatus.kt       porte, qualità, stato "in onda", testo di stato
        DeviceName.kt                nome predefinito della TV preso da Android
        protocol/                    frame, lettore e scrittore, messaggio hello
        sender/                      CaptureService, AudioCapture, CastHub e i suoi spettatori
        receiver/                    CastPlayerActivity, CastPlayer, AudioPlayer
        discovery/                   pacchetti UDP, risponditore, ricerca, lista delle TV
        web/                         server HTTP e muxer fMP4
      data/                          elenco app, ordinamento, impostazioni
      network/                       indirizzo del dispositivo
      weather/                       client Open-Meteo e parser
      ui/                            HomeScreen, SettingsScreen, LauncherRoot, indicatore di stato
  app/src/test/                      test JUnit
Extra/
  Build/                             APK compilati
  Immagini/                          logo e screenshot
```

## Compilare e installare

Servono JDK 17 o superiore e l'SDK Android (minSdk 26, targetSdk 34).

1. Apri la cartella `TVLauncher` in Android Studio, oppure da riga di comando:
   ```bash
   cd TVLauncher
   ./gradlew testDebugUnitTest lintDebug
   ./gradlew assembleRelease
   ```
2. L'APK release è in `TVLauncher/app/build/outputs/apk/release/app-release.apk`; una copia pronta è in
   [`Extra/Build`](Extra/Build). La firma release legge `keystore.properties` e `release.jks`, entrambi esclusi dal repository:
   senza di loro l'APK non è firmato.
3. Installalo sulla TV:
   ```bash
   adb connect IP-DELLA-TV:5555
   adb install -r "Extra/Build/TV Launcher V1.0.0.0 cast.apk"
   # facoltativo: concede subito il permesso audio, usato solo per catturare l'audio delle app
   adb shell pm grant it.tvlauncher.home android.permission.RECORD_AUDIO
   ```
   `-r` aggiorna senza cancellare le impostazioni, a patto che l'APK sia firmato con la stessa chiave di quello installato.
4. Premi Home sulla TV e scegli **TV Launcher** → "Sempre". Il launcher originale resta installato.

## Impostazioni

Dalla home, la casella **Impostazioni**. La casella **TVAirCast** apre direttamente la pagina della condivisione, che si raggiunge anche dalle impostazioni.

- **Luogo del meteo**: cerca una città per nome.
- **Temperatura**: °C o °F. **Orologio**: 12 o 24 ore. **Sfondo**: lo sfondo.
- **App visibili**: nascondi o mostra ogni app. **App per telefono**: mostra o nascondi le app senza ingresso per TV.
- **Trasmissione schermo**: nome della TV, avvio e arresto, TV che trasmettono ora, IP manuale.
- **Impostazioni di sistema**: scorciatoia alle impostazioni di Android (rete, audio, schermo).

## Stato

Un progetto personale, in uso su un paio di TV e un box. La home, la condivisione e la pagina per il browser funzionano, ma ci sono alcune cose da sapere:

- **Nessuna password.** Chiunque sia sulla stessa rete e conosca l'indirizzo può guardare mentre trasmetti. Usalo solo su una rete di cui ti fidi.
  Il pallino rosso e la scritta sulla home mostrano sempre quando sei in onda.
- **Contenuti protetti.** Le app con DRM o `FLAG_SECURE` mostrano uno schermo nero, e alcune app bloccano la cattura dell'audio.
- **L'audio** richiede Android 10 o superiore e il permesso `RECORD_AUDIO`. Senza, si condivide solo il video.
- **La qualità** è fissa a 720p, 30 fps, 3 Mbps. Con più spettatori il limite è il Wi-Fi del Sender.
- **Errore alla prima connessione** (`0x80001001`): su alcune TV il decoder hardware fallisce alla prima connessione dopo l'avvio. Premendo di nuovo **Guarda** funziona.
- **Consenso alla cattura dello schermo**: Android lo chiede a ogni avvio, e una TV senza quella finestra non può trasmettere. Può comunque guardare.
- **Sincronia nel browser**: audio e video hanno lo stesso orologio perché il browser possa allinearli, ma lo sfasamento non è stato misurato.
