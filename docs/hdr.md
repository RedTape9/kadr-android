# HDR, Bildwiederholrate und Decoder

Stand: LibVLC für Android 3.7.8. Was hier als „ungeprüft“ steht, braucht ein echtes Gerät mit HDR-Bildschirm; der Emulator und die Tests können es nicht zeigen.

## Weg des Bildes

| Weg | Wann | Folge für HDR |
| --- | --- | --- |
| Hardware-Decoder zeichnet direkt auf eine `SurfaceView` | Normalfall | Das System erhält die Bilder des Decoders unverändert und gibt sie aus. Nur auf diesem Weg ist echtes HDR möglich. |
| `TextureView` | sobald Farben, Helligkeit oder Spiegelung verändert werden | Das Bild durchläuft die normale Oberfläche der App; HDR ist dann nicht zu erwarten. |
| Software-Decoder | auf Wunsch, nach einem Fehler, bei Gamma und den meisten Deinterlacern | LibVLC wandelt das Bild selbst um und zeichnet SDR. Die Qualität der Umwandlung ist ungeprüft. |

## Was in der Bibliothek steckt

Geprüft wurde die mitgelieferte `libvlc.so` (arm64) auf Zeichenketten. Das zeigt, was vorhanden ist, nicht, ob es richtig funktioniert.

| Befund | Bedeutung |
| --- | --- |
| `color-standard`, `color-transfer`, `color-range` kommen beim MediaCodec-Decoder vor | LibVLC kann dem Decoder Farbraum und Kennlinie (PQ, HLG) nennen. |
| `hdr-static-info` kommt nicht vor | Die Helligkeitsangaben aus dem Container (Mastering Display, MaxCLL) gibt LibVLC wohl nicht weiter. Stehen sie im Videostrom, kann der Decoder sie selbst lesen. |
| `ANativeWindow_setBuffersDataSpace` und `setFrameRate` kommen nicht vor | Selbst gezeichnete Bilder werden nicht als HDR gekennzeichnet; um die Bildwiederholrate kümmert sich Kadr. |

## Formate

| Format | Erwartung | Stand |
| --- | --- | --- |
| HDR10, HLG | Ausgabe über den Hardware-Weg, wenn Decoder und Bildschirm es melden. Auf SDR-Bildschirmen rechnet Android um. | ungeprüft |
| HDR10+ | Die dynamischen Angaben gehen durch den Decoder; ob sie wirken, entscheidet das Gerät. Mindestens die HDR10-Grundlage sollte zu sehen sein. | ungeprüft |
| Dolby Vision, Profile 8 und 7 | Wiedergabe der HDR10- oder HLG-Grundschicht. Die Dolby-Daten werden vermutlich nicht genutzt. | ungeprüft |
| Dolby Vision, Profil 5 | Ohne Dolby-Decoder sind falsche Farben (grün, violett) wahrscheinlich. | ungeprüft |

**Was das Gerät meldet**, steht im Player unter „Mehr“ → „Medieninfo“: die HDR-Formate des Bildschirms (`Display.HdrCapabilities`) und die der Hardware-Decoder (`MediaCodecList`, Profile von HEVC, VP9 und AV1). Für HLG gibt es kein eigenes Decoderprofil; dass es in der zweiten Zeile fehlt, bedeutet daher nichts. Bei Dateien nennt die Medieninfo außerdem Farbraum und Kennlinie des Videos.

## Prüfen am Gerät

1. Medieninfo öffnen und beide HDR-Zeilen notieren.
2. Je ein Testvideo in HDR10, HLG, HDR10+ und Dolby Vision 5 und 8 abspielen, ohne Bildanpassungen.
3. Während der Wiedergabe `adb shell dumpsys SurfaceFlinger` aufrufen. Die Ebene des Videos sollte `BT2020_PQ` oder `BT2020_HLG` als Dataspace tragen; Fernseher zeigen den Modus meist auch selbst an.
4. Dasselbe auf einem SDR-Bildschirm: Das Bild darf weder flau noch überstrahlt sein.
5. Das Ergebnis mit Gerät und Android-Version hier eintragen.

| Gerät | Android | HDR10 | HLG | HDR10+ | Dolby Vision |
| --- | --- | --- | --- | --- | --- |
| noch keines | | | | | |

## Bildwiederholrate

Einstellungen → Wiedergabe → „Bildwiederholrate anpassen“, ab Werk an.

- **Ab Android 11** meldet Kadr die Bilder pro Sekunde (mal Geschwindigkeit) mit `Surface.setFrameRate`. Das System entscheidet. Handys wechseln nur ohne Flackern; auf Fernsehern darf es ab Android 12 sichtbar umschalten, sofern die Systemeinstellung „Inhalts-Bildrate anpassen“ das zulässt.
- **Bis Android 10** wählt Kadr einen Modus gleicher Auflösung, dessen Rate ein Vielfaches ist (24 → 24, 48, 120; 25 → 50; 30 → 60). Passt keiner auf 0,2 % genau, bleibt alles, wie es ist.
- Beim Verlassen des Players, nach einem Fehler und beim Ausschalten der Option wird der Wunsch zurückgenommen.
- Nennt das Medium keine Bildrate, was bei Livestreams vorkommt, geschieht nichts. Bei Farbanpassungen (`TextureView`) gibt es ab Android 11 ebenfalls keine Anpassung.

## Decoder

| Auswahl | Verhalten |
| --- | --- |
| Hardware, bei Fehlern Software | LibVLC versucht zuerst MediaCodec. Meldet es ein unlesbares Format oder kommt trotz laufender Wiedergabe 8 Sekunden lang kein einziges Bild, öffnet Kadr das Video einmal neu mit Software, an derselben Stelle. Das gilt nur für dieses Video. Steht die Wiedergabe still oder reißt die Verbindung ab, ist nicht der Decoder schuld: Dann verbindet Kadr nur neu und behält den Decoder bei. |
| Nur Hardware | Kein Ausweichen; ein Fehler wird angezeigt. |
| Software | Nie MediaCodec. |
