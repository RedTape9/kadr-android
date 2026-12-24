# Kadr

[English](README.md) · **Deutsch** · [Русский](README.ru.md)

Ein Videoplayer für Android 8.1 und neuer. Die Oberfläche gibt es auf Englisch, Deutsch und Russisch, ohne Werbung, Konten oder Analysedienste.

<img src="docs/library.de.png" width="216" alt="Mediathek von Kadr"> <img src="docs/player.png" width="470" alt="Videosteuerung im Querformat">

## Schnellstart

1. **Video öffnen** antippen und eine oder mehrere Dateien auswählen. Gemeinsam ausgewählte Dateien bilden eine Warteschlange. Die Ordnertaste fügt Videos aus verschachtelten Ordnern hinzu. Die Kettentaste öffnet HTTP, HTTPS oder RTSP.
2. Das Herz antippen, um ein Video zu den Favoriten hinzuzufügen. Eine Videozeile gedrückt halten, um das Video in eine benannte Playlist aufzunehmen, aus der Mediathek zu entfernen oder von Anfang an zu starten. Beim Entfernen aus der Mediathek bleibt die Originaldatei erhalten.
3. Playlists über die Listentaste in der Kopfzeile öffnen. Einen Eintrag in der Playlist gedrückt halten, um ihn zu entfernen. Auch ohne gespeicherte Playlist lässt sich eine Warteschlange aus der aktuellen Suche oder den Favoriten starten.

## Wiedergabe

| Aktion | Wo zu finden |
| --- | --- |
| Spulen | Zeitleiste, horizontales Wischen, Doppeltippen am Rand für ±10 Sekunden |
| Pause | Mittlere Taste, Doppeltippen in der Mitte, Leertaste |
| Helligkeit und Lautstärke | Vertikales Wischen links beziehungsweise rechts |
| Geschwindigkeit von 0,25× bis 4× | Geschwindigkeitstaste unten |
| Tonspuren, Equalizer-Voreinstellungen und Tonversatz | Schallwellensymbol |
| Eingebettete und externe Untertitel, Zeitversatz | CC-Taste. Externe Dateien bis 8 MiB, zum Beispiel SRT, ASS, SSA und VTT |
| Skalierung, Seitenverhältnis, Drehung, Berührungssperre | Untere Leiste |
| Bild-in-Bild | Fenstersymbol oben, sofern das Gerät die Funktion unterstützt |
| Lesezeichen, Kapitel, Mischen, Wiederholung, Sleeptimer und Hintergrundton | Menü „Mehr“ |
| Abschnitt wiederholen | Im Menü „Mehr“ Punkt A und dann B setzen. Erneutes Antippen hebt die Schleife auf |
| Hardware- oder Softwaredecodierung | „Mehr“ → „Decoder“ |

Die Position wird beim Pausieren, beim Wechsel zwischen Videos und regelmäßig während der Wiedergabe gespeichert. Die letzten 2 % gelten als Ende. Hintergrundton ist standardmäßig ausgeschaltet. Die Wiedergabe lässt sich über die Systembenachrichtigung und Medientasten steuern.

Bricht ein Netzwerkstream ab, verbindet sich Kadr mit wachsendem Abstand von selbst neu und erklärt nach fünf erfolglosen Versuchen das Problem. Als live gelten Streams ohne bekannte Dauer; für sie wird keine Position gespeichert. Anrufe pausieren die Wiedergabe, danach geht es weiter, sofern nicht selbst pausiert wurde.

### Kompatibilität und Daten

Der Player verwendet LibVLC 3.7.8. Die Mediathek erkennt MP4, M4V, MKV, AVI, MOV, WebM, WMV, FLV, MPEG, TS, M2TS, VOB, 3GP, OGV und weitere Formate. Beim Import eines Ordners entscheidet die Dateiendung über die Aufnahme in den Katalog. Ob eine Datei abgespielt werden kann, hängt von Codecs, Profil, Leistung, Unversehrtheit der Datei und dem Zugriff darauf ab. Bei schwierigen Dateien hilft möglicherweise der Softwaredecoder. DRM-geschützte Dienste, Chromecast, Cloud-Synchronisierung und verschlüsselter Speicher werden nicht unterstützt.

Videos werden über den Systemdialog von Android geöffnet, ohne Leseberechtigung für den gesamten Speicher. Aus einer anderen App geöffnete Dateien müssen eventuell erneut ausgewählt werden. Verlauf, vollständige URLs, Lesezeichen und Playlists werden lokal gespeichert. Keine geheimen Links verwenden. Für eine vertrauliche Verbindung HTTPS wählen. Externe Untertitel werden in den App-Cache kopiert. Das Löschen der App-Daten in Android entfernt alle Einstellungen und die Mediathek von Kadr.

## Build und Tests

Benötigt werden JDK 17 oder 21, Android SDK Platform 36, Build Tools 35.0.0 und Platform Tools. Das Stammverzeichnis in Android Studio öffnen oder `ANDROID_HOME` setzen und die folgenden Befehle ausführen.

```sh
./gradlew test lintDebug assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Das Debug-APK ist mit einem Testschlüssel signiert. Für eine Veröffentlichung ist eine eigene Release-Signatur nötig. Unter Windows `gradlew.bat` verwenden.

| Testsuite | Befehl |
| --- | --- |
| Kern ohne Android | `./gradlew :core:test` |
| IPTV ohne Android | `./gradlew :iptv:test` |
| Oberfläche, Speicherung, Dienst und Darstellung mit Robolectric | `./gradlew :app:testDebugUnitTest` |
| Decodierung auf einem angeschlossenen Android-Testgerät | `./gradlew :app:connectedDebugAndroidTest` |

Die Gerätetests öffnen synthetische Clips über einen privaten FileProvider des Debug-Builds und prüfen den LibVLC-Zähler decodierter Bilder. Zum erneuten Erzeugen der Clips dient `scripts/samples.sh` mit FFmpeg, libx264, libx265 und libvpx. Die ursprünglichen Testvideos sind bereits im Repository enthalten. Die Bildschirme aus Robolectric werden in `app/build/screens` gespeichert.

## Architektur

- **core** — ein Java-17-Modul ohne Android. `Library` ist für Katalog und Position zuständig, `Playlists` für Sammlungen, `Playback` für Warteschlange und Wiederholungsregeln, `Session` für Übergänge und Speicherung, `Controls` für Gestenberechnung und Untertitelgrenzen.
- **iptv** — ein Java-17-Modul ohne Android. `IptvSource` ist die Schnittstelle für jedes Format, umgesetzt von `M3uSource` und `XtreamSource`; `XmltvGuide` liest Programmdaten, `Http` lädt mit Grenzen herunter. Alles wird als Datenstrom gelesen. In der App ist `Iptv` der Einstiegspunkt; Bildschirme gibt es dafür noch nicht.
- **app** — Android-Adapter und Oberfläche. `Storage` implementiert `Library.Store` und `Playlists.Store` in einem Hintergrundthread auf Basis des SQLite-Schemas in `Database`; `LegacyData` übernimmt die Daten aus Version 0.1.0, `VlcEngine` implementiert `VideoEngine`. `PlaybackService` verwaltet Lebenszyklus, Audiofokus und MediaSession. `Kadr` erzeugt die gemeinsame Mediathek.
- **Erweiterung** — mit einem fehlschlagenden Test im passenden Modul beginnen. Für eine neue Wiederholungsregel zum Beispiel ein Szenario in `PlaybackTest` ergänzen, danach die Umsetzung in `Playback` und den Menüpunkt in `PlayerMenus`. Schemaänderungen kommen als neuer Schritt in `Database.migrate`. Nur `VlcEngine` und `VlcMedia` kennen LibVLC. Eine andere Video-Engine muss `VideoEngine` implementieren und `MediaEngineContract` bestehen.
- **Übersetzungen** — alle Texte der Oberfläche liegen in `app/src/main/res/values*/strings*.xml`, Englisch ist der Standard. Für eine neue Sprache genügt ein Ordner `values-<Code>` mit allen Texten. Tests und Lint melden Lücken.

## Lizenzen

Der Quellcode von Kadr steht unter der [MIT-Lizenz](LICENSE). Für Komponenten Dritter gelten eigene Bedingungen. Die Engine [LibVLC für Android](https://code.videolan.org/videolan/vlc-android) wird über [Maven Central](https://central.sonatype.com/artifact/org.videolan.android/libvlc-all/3.7.8) bezogen. Vor der Weitergabe eines Binär-Builds die Lizenzen der einzelnen nativen Bibliotheken und die Vorgaben zur Bereitstellung ihres Quellcodes prüfen.
