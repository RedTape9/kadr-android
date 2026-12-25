# Leistung, Stabilität und Fehlerberichte

## Zielwerte und Messung

Gemessen mit `scripts/measure.sh` auf einem Emulator (Android 14, x86_64, Software-Decoder) in GitHub Actions, Debug-Variante. Bis Dezember 2026 lief die Messung unter Android 11; warum nicht mehr, steht unter „Speicher bei langer Wiedergabe“. Diese Werte zeigen Verschlechterungen, sagen aber **wenig über echte Geräte**.

| Größe | Zielwert | Gemessen | Prüfung |
| --- | --- | --- | --- |
| Kaltstart bis zum ersten Bild der Mediathek, Median aus 5 | unter 1,5 s auf dem Gerät | 1,30 und 1,34 s (zwei Läufe); unter Android 11 waren es 0,67 bis 0,91 s | Lauf schlägt ab 4 s fehl (`KADR_START_LIMIT`) |
| Umschaltzeit bis zum Bild, Median aus 25 | unter 2 s, langsamste unter 5 s | 45 und 66 ms, langsamste 69 ms; nur zwischen zwei lokalen Dateien, **mit echten Sendern noch nicht gemessen** | nur gemessen |
| Speicherzuwachs nach 20 geöffneten und geschlossenen Playern | unter 40 MB | 1 MB | Test |
| Engines, die danach noch im Speicher sind | höchstens 1 | 1 | Test |
| Speicherzuwachs bei einem Stream ohne Ende, gesamt | unter 60 MB | 0,4 und 0,7 MB in 30 Minuten (zwei Läufe) | Test |
| davon nativ angefordert und nicht zurückgegeben | unter 8 MB | 75 kB in 30 Minuten (beide Läufe) | Test |
| Akku bei Live-TV mit Hardware-Decoder | unter 12 % je Stunde bei mittlerer Helligkeit | **nicht gemessen** | nur am Gerät |

## Noch nicht gemessen

- **8 Stunden Live-TV.** Der längste Lauf bisher dauerte 30 Minuten mit einem lokalen, endlos wiederholten Clip. Ein Job bei GitHub darf höchstens 6 Stunden dauern, deshalb geht das nur an einem eigenen Gerät (siehe unten).
- **Akku.** Ein Emulator hat keinen.
- **Umschaltzeit mit echten Sendern.** Sie hängt vor allem vom Anbieter ab.
- **Alles auf echten, älteren Geräten**, mit Hardware-Decoder und auf dem Fernseher.

Am eigenen Gerät, per USB verbunden und für den langen Lauf am Ladegerät:

```sh
./gradlew assembleDebug assembleDebugAndroidTest
scripts/measure.sh          # Start, Umschalten, Speicher; einige Minuten
scripts/measure.sh 480      # dazu 8 Stunden Wiedergabe
```

Das Ergebnis steht in `app/build/measurements.txt`. Das Skript installiert die Debug-Variante; eine App mit anderer Signatur muss vorher deinstalliert werden.

Für den Akku ohne Kabel: `adb shell dumpsys batterystats --reset`, eine Stunde Live-TV ansehen, dann `adb shell dumpsys batterystats dev.kadr.player`.

## Was wann läuft

| Lauf | Android | Inhalt |
| --- | --- | --- |
| Jeder Pull Request (`ci.yml`) | 11 | alle Gerätetests, vom Stabilitätstest nur vier Runden Öffnen und Schließen |
| Jede Nacht und von Hand (`nightly.yml`) | 8.1 und 15 | alle Gerätetests, dazu der Widevine-Teststream |
| Jede Nacht und von Hand (`nightly.yml`) | 14 | Messungen mit 30 Minuten Wiedergabe, von Hand 0 bis 240 |

Der nächtliche Lauf beginnt erst, wenn der Workflow auf `main` liegt. Die Versionen dazwischen (9, 10, 12 und 13) und Android 16 prüft niemand automatisch. Unter Android 14 laufen nur die Messungen, nicht alle Gerätetests.

## Speicher bei langer Wiedergabe

Unter Android 11 wuchs der native Speicher im Emulator um etwa 3 MB je Minute, in 30 Minuten um 84 bis 85 MB. **Ursache ist der Grafiktreiber des Emulators** (`libEGL_emulation.so`), nicht die App und nicht LibVLC: Bei jedem `eglMakeCurrent` bleibt ein Block liegen, und LibVLC ruft das für jedes gezeigte Bild zweimal auf.

Belege aus Vergleichsläufen von je 10 Minuten, Zuwachs des nativen Speichers nach zwei Minuten Aufwärmen:

| Android 11 | kB je Minute |
| --- | --- |
| App; nur `VlcEngine`; ohne Abfragen; lokale Datei statt `Relay`; `TextureView`; nur LibVLC ohne Klassen der App | 2931 bis 3094 |
| LibVLC ohne Bild, mit `--vout=dummy` oder mit `--vout=android_display` (ohne OpenGL) | 1 bis 2 |

- Die Aufzeichnung aller Speicheranforderungen (`libc.debug.malloc`) führt 18,06 von 18,06 MB Zuwachs auf diese beiden Aufrufe zurück. Für App und LibVLC zusammen bleiben wenige Kilobyte.
- `eglMakeCurrent` allein, **ohne Player**, verliert unter Android 11 1648 Byte je Aufruf. Bei 32 Aufrufen je Sekunde sind das 3090 kB je Minute, gemessen wurden 3093.
- Der Treiber verliert auch unter Android 8.1 (etwa 900 Byte) und 10 (1280 Byte), unter 12, 13, 14 und 15 nichts. Dort bleibt auch der native Speicher der App gleich.

Deshalb misst `nightly.yml` unter Android 14. Der native Speicher schwankt dort so wenig, dass für ihn eine engere Grenze von 8 MB gilt; schon ein Leck von 0,3 MB je Minute fällt in 30 Minuten auf. `driver_lost_per_call_bytes` in den Messwerten zeigt, was der Treiber allein verliert (`GraphicsDriver`). Steht dort auf einem eigenen Gerät deutlich mehr als 0, liegt der Zuwachs nicht an der App. **Treiber echter Geräte sind nicht geprüft.**

## Behoben: geschlossene Player blieben im Speicher

Unter Android 14 blieben alle 25 geöffneten Player im Speicher, je Player rund 1 MB. `Tv.is` fragte `UiModeManager` mit der Activity ab, und das System hält diesen Context dort dauerhaft fest. Ebenso hielt `ConnectivityManager` unter Android 12 und 13 den ersten `PlaybackService` fest. Beide werden jetzt über die Anwendung abgefragt (`SystemServices`, geprüft in `HeldContextTest`). Danach blieb unter Android 11 bis 15 nach sechs geschlossenen Playern keiner übrig.

## Weitere Beobachtungen

- Unter Android 15 blieb in drei von sechs Läufen eine einzelne Wiedergabe kurz nach dem ersten Start des Emulators stehen. Seit die Tests 90 Sekunden später beginnen, trat das in zwei Läufen nicht auf. Die Ursache ist nicht geklärt.
- Unter Android 8.1 ist das Speichern in die Galerie nur geprüft, wenn die Berechtigung schon beim Start der App vorliegt, nicht direkt nach der Rückfrage in der App.

## Fehlerberichte

- Bei einem Absturz schreibt `Crashes` einen Bericht auf das Gerät. Beim nächsten Start weist die App einmal darauf hin. **Gesendet wird nichts**; teilen lässt er sich nur von Hand unter Einstellungen → Über, nachdem er vollständig angezeigt wurde.
- Enthalten sind App- und Android-Version, Gerät, Prozessor, Speicher, Zeitpunkt und die Stellen im Code. **Meldungstexte bleiben weg**, weil sie Adressen, Dateinamen oder Zugangsdaten enthalten können. Ausgenommen sind feste, geprüfte Formen, die nur Zahlen und Typnamen enthalten (`CrashReport`, `CrashReportTest`).
- Abstürze im nativen Code von LibVLC erfasst der Bericht nicht.
- Debug-Varianten protokollieren mit `StrictMode` langsame Zugriffe auf dem Hauptthread und nicht geschlossene Objekte.
- Analyse-Dienste gibt es keine.
