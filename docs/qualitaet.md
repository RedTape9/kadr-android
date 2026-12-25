# Leistung, Stabilität und Fehlerberichte

## Zielwerte und Messung

Gemessen mit `scripts/measure.sh` auf einem Emulator (Android 11, x86_64, Software-Decoder) in GitHub Actions, Debug-Variante. Diese Werte zeigen Verschlechterungen, sagen aber **wenig über echte Geräte**.

| Größe | Zielwert | Gemessen | Prüfung |
| --- | --- | --- | --- |
| Kaltstart bis zum ersten Bild der Mediathek, Median aus 5 | unter 1,5 s auf dem Gerät | M_START | Lauf schlägt ab 4 s fehl (`KADR_START_LIMIT`) |
| Umschaltzeit bis zum Bild, Median aus 25 | unter 2 s, langsamste unter 5 s | M_SWITCH, langsamste M_SLOW, lokale Datei ohne Netz | nur gemessen |
| Speicherzuwachs nach 20 geöffneten und geschlossenen Playern | unter 40 MB | M_ROUNDS | Test |
| Engines, die danach noch im Speicher sind | höchstens 1 | M_ENGINES | Test |
| Speicherzuwachs bei einem Stream ohne Ende | unter 60 MB | M_SOAK in M_MIN Minuten | Test |
| Akku bei Live-TV mit Hardware-Decoder | unter 12 % je Stunde bei mittlerer Helligkeit | **nicht gemessen** | nur am Gerät |

## Noch nicht gemessen

- **8 Stunden Live-TV.** Der längste Lauf bisher dauerte M_MIN Minuten mit einem lokalen, endlos wiederholten Sender. Ein Job bei GitHub darf höchstens 6 Stunden dauern, deshalb geht das nur an einem eigenen Gerät (siehe unten).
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
| Jede Nacht und von Hand (`nightly.yml`) | 11 | Messungen mit 30 Minuten Wiedergabe, von Hand 0 bis 240 |

Der nächtliche Lauf beginnt erst, wenn der Workflow auf `main` liegt. Die Versionen dazwischen (9, 10, 12 bis 14) und Android 16 prüft niemand automatisch.

NIGHTLY_NOTES

## Fehlerberichte

- Bei einem Absturz schreibt `Crashes` einen Bericht auf das Gerät. Beim nächsten Start weist die App einmal darauf hin. **Gesendet wird nichts**; teilen lässt er sich nur von Hand unter Einstellungen → Über, nachdem er vollständig angezeigt wurde.
- Enthalten sind App- und Android-Version, Gerät, Prozessor, Speicher, Zeitpunkt und die Stellen im Code. **Meldungstexte bleiben weg**, weil sie Adressen, Dateinamen oder Zugangsdaten enthalten können. Ausgenommen sind feste, geprüfte Formen, die nur Zahlen und Typnamen enthalten (`CrashReport`, `CrashReportTest`).
- Abstürze im nativen Code von LibVLC erfasst der Bericht nicht.
- Debug-Varianten protokollieren mit `StrictMode` langsame Zugriffe auf dem Hauptthread und nicht geschlossene Objekte.
- Analyse-Dienste gibt es keine.
