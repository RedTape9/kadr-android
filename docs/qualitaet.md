# Leistung, Stabilität und Fehlerberichte

## Zielwerte und Messung

Gemessen mit `scripts/measure.sh` auf einem Emulator (Android 11, x86_64, Software-Decoder) in GitHub Actions, Debug-Variante. Diese Werte zeigen Verschlechterungen, sagen aber **wenig über echte Geräte**.

| Größe | Zielwert | Gemessen | Prüfung |
| --- | --- | --- | --- |
| Kaltstart bis zum ersten Bild der Mediathek, Median aus 5 | unter 1,5 s auf dem Gerät | 0,67 bis 0,91 s (sechs Läufe) | Lauf schlägt ab 4 s fehl (`KADR_START_LIMIT`) |
| Umschaltzeit bis zum Bild, Median aus 25 | unter 2 s, langsamste unter 5 s | 23 bis 44 ms, langsamste 93 ms; nur zwischen zwei lokalen Dateien, **mit echten Sendern noch nicht gemessen** | nur gemessen |
| Speicherzuwachs nach 20 geöffneten und geschlossenen Playern | unter 40 MB | 0,4 bis 3 MB | Test |
| Engines, die danach noch im Speicher sind | höchstens 1 | 1 | Test |
| Speicherzuwachs bei einem Stream ohne Ende | unter 60 MB | **84 bis 85 MB in 30 Minuten, Ziel verfehlt** | Test, schlägt zurzeit fehl |
| Akku bei Live-TV mit Hardware-Decoder | unter 12 % je Stunde bei mittlerer Helligkeit | **nicht gemessen** | nur am Gerät |

## Noch nicht gemessen

- **8 Stunden Live-TV.** Der längste Lauf bisher dauerte 30 Minuten mit einem lokalen, endlos wiederholten Clip und verfehlte das Ziel (siehe unten). Ein Job bei GitHub darf höchstens 6 Stunden dauern, deshalb geht das nur an einem eigenen Gerät (siehe unten).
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

## Offen: Speicher wächst bei langer Wiedergabe

In fünf Läufen von 30 Minuten wuchs der Speicher jedes Mal um 84 bis 85 MB, gleichmäßig um etwa 3 MB je Minute. Der Zuwachs liegt im nativen Speicher (im letzten Lauf von 52 auf 137 MB), Java bleibt bei 10 MB. Hochgerechnet wären das in 8 Stunden rund 1,5 GB. Das Kriterium „ohne Speicherleck“ ist damit **nicht erfüllt**.

Die Ursache ist nicht geklärt. Zeitsprünge im Testclip sind es nicht: Mit fortlaufender Zeit (`EndlessChannel`) war der Zuwachs gleich. Offen ist, ob LibVLC, der Player, die Weitergabe über `Relay` oder die Messung selbst (alle 30 Sekunden) ihn verursacht. Nächster Schritt: dieselbe Wiedergabe nur mit `VlcEngine`, dann ohne `Relay` und mit selteneren Messungen. Solange der Zuwachs über 60 MB liegt, schlägt der Messlauf in `nightly.yml` fehl.

## Weitere Beobachtungen

- Unter Android 15 blieb in drei von sechs Läufen eine einzelne Wiedergabe kurz nach dem ersten Start des Emulators stehen. Seit die Tests 90 Sekunden später beginnen, trat das in zwei Läufen nicht auf. Die Ursache ist nicht geklärt.
- Unter Android 8.1 ist das Speichern in die Galerie nur geprüft, wenn die Berechtigung schon beim Start der App vorliegt, nicht direkt nach der Rückfrage in der App.

## Fehlerberichte

- Bei einem Absturz schreibt `Crashes` einen Bericht auf das Gerät. Beim nächsten Start weist die App einmal darauf hin. **Gesendet wird nichts**; teilen lässt er sich nur von Hand unter Einstellungen → Über, nachdem er vollständig angezeigt wurde.
- Enthalten sind App- und Android-Version, Gerät, Prozessor, Speicher, Zeitpunkt und die Stellen im Code. **Meldungstexte bleiben weg**, weil sie Adressen, Dateinamen oder Zugangsdaten enthalten können. Ausgenommen sind feste, geprüfte Formen, die nur Zahlen und Typnamen enthalten (`CrashReport`, `CrashReportTest`).
- Abstürze im nativen Code von LibVLC erfasst der Bericht nicht.
- Debug-Varianten protokollieren mit `StrictMode` langsame Zugriffe auf dem Hauptthread und nicht geschlossene Objekte.
- Analyse-Dienste gibt es keine.
