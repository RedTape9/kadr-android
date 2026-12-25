# Kadr

[English](README.md) · **Deutsch** · [Русский](README.ru.md)

Ein Videoplayer für Android 8.1 und neuer. Die Oberfläche gibt es auf Englisch, Deutsch, Spanisch, Französisch, Italienisch, Polnisch, Türkisch, Russisch, Ukrainisch und Arabisch, ohne Werbung, Konten oder Analysedienste.

<img src="docs/library.de.png" width="216" alt="Mediathek von Kadr"> <img src="docs/player.png" width="470" alt="Videosteuerung im Querformat">

## Schnellstart

1. **Video öffnen** antippen und eine oder mehrere Dateien auswählen. Gemeinsam ausgewählte Dateien bilden eine Warteschlange. Die Ordnertaste fügt einen Ordner samt Unterordnern hinzu; Kadr sucht dort bei jedem Start und beim Herunterziehen der Liste nach neuen und gelöschten Dateien. Die Kettentaste öffnet Netzwerkadressen (HTTP, HTTPS, RTSP, RTMP, MMS, UDP, RTP).
2. Rechts über der Liste zwischen Liste, Raster und Ordnern umschalten; Filter und Sortierung liegen in der Kopfzeile. Das Herz antippen, um ein Video zu den Favoriten hinzuzufügen. Ein Video gedrückt halten, um eines oder mehrere auszuwählen und sie in eine Playlist oder die Favoriten aufzunehmen, aus der Mediathek zu entfernen oder eines von Anfang an zu starten. Beim Entfernen aus der Mediathek bleibt die Originaldatei erhalten. Verschwundene Dateien werden gekennzeichnet, nicht gelöscht.
3. Playlists über die Listentaste in der Kopfzeile öffnen. In einer Playlist lassen sich Einträge am Griff ziehen; mit Steuerkreuz oder Screenreader öffnet der Griff stattdessen ein Menü. Playlists können umbenannt, kopiert und als M3U, XSPF oder PLS importiert und exportiert werden. Ein Filter lässt sich als dynamische Playlist behalten.
4. Kadr öffnet auch Videos, Links und Playlist-Dateien aus anderen Apps und nimmt geteilte Links und Dateien an. Einträge fremder Listen führen ins Netzwerk oder zu Videos, die bereits in der Mediathek sind, nie zu anderen lokalen Dateien.

## Live-TV

Kadr enthält keine Sender. Unter **Live-TV** lassen sich eigene M3U-Listen (Adresse, Datei, Text oder Teilen-Menü) und Xtream-Konten hinzufügen, außerdem Stalker- und Ministra-Portale mit der vom Anbieter zugeteilten MAC-Adresse sowie FRITZ!Box, HDHomeRun, Enigma2 und TVHeadend. Listen dürfen auch XSPF, PLS, ASX oder [JSON](docs/listenformate.md) sein. Zugangsdaten werden mit dem Android Keystore verschlüsselt.

- **Finden:** Gruppen, Suche über Sender, Sendungen, Filme und Serien, Favoriten, eigene Gruppen und zuletzt gesehene Sender. Gedrückthalten öffnet die Bearbeitung, auch für mehrere Sender auf einmal.
- **Ansehen:** Umschalten durch Wischen zur Seite oder in der Mitte nach oben und unten, Sender- oder Pfeiltasten oder Nummerneingabe. Der Listenknopf zeigt Sender und Programm über dem Bild. Fällt ein Stream aus, versucht Kadr die nächste Variante.
- **Programmdaten:** XMLTV als Adresse oder Datei, auch gz, xz und zip. Viele Listen bringen sie mit. Der Kalenderknopf öffnet ein Raster aus Sendern und Zeiten, auch über dem laufenden Bild.
- **Archiv und Erinnerungen:** Vergangene Sendungen starten aus dem Programm, wenn der Anbieter sie aufbewahrt. Kadr erinnert an kommende Sendungen, schaltet auf Wunsch um und achtet auf Stichwörter.
- **Filme und Serien:** Beschreibung, Trailer, Fortschritt, Merkliste und automatisch die nächste Folge.
- **Quellen:** automatische Aktualisierung, auf Wunsch nur im WLAN, dazu Qualitätsgrenze, Puffer, Proxy und udpxy.

Die unterstützten Protokolle stehen in [docs/protokolle.md](docs/protokolle.md).

## Netzwerk und Downloads

**Netzwerk** in der Navigation öffnet Server, Freigaben und Downloads. Zugangsdaten werden mit dem Android Keystore verschlüsselt.

- **Server:** SMB, SFTP, NFS, FTP und WebDAV sowie DLNA, Jellyfin, Emby und Plex. Server im Heimnetz werden gefunden, andere über ihre Adresse hinzugefügt. Passende Untertitel neben dem Video werden angeboten, ganze Ordner lassen sich in die Mediathek aufnehmen.
- **Fortschritt:** Jellyfin, Emby und Plex erfahren, wie weit ein Video gesehen wurde, und Kadr setzt dort fort, wo ein anderes Gerät aufgehört hat.
- **Downloads:** Warteschlange mit Pause und Fortsetzen, Speicherort frei wählbar, standardmäßig nur im WLAN. Für SMB, SFTP und NFS nicht verfügbar.
- **Andere Geräte:** Eine Taste im Player schickt das Video an einen Chromecast, sobald einer gefunden wurde, oder an einen Fernseher mit DLNA. Der Fernseher holt Dateien und HTTP-Adressen unverändert ab; Formate, die er nicht kennt, werden abgelehnt. Untertitel erscheinen auf anderen Geräten nicht. Mit echten Geräten ist das noch nicht geprüft.

Was gegen welche Server geprüft wurde, steht in [docs/protokolle.md](docs/protokolle.md).

## Erscheinungsbild

Hell, Dunkel, Schwarz für AMOLED-Bildschirme oder wie das System, dazu fünf Akzentfarben (Einstellungen → Erscheinungsbild). Der Player bleibt über dem Video dunkel; seine Menüs erscheinen hochkant unten und im Querformat an der Seite, sodass das Video sichtbar bleibt. Auf Tablets und aufgeklappten Falthandys stehen Liste und Inhalt nebeneinander. Der Bereich „Filme und Serien“ fasst erkannte Dateien der Mediathek und die Kataloge der TV-Quellen zusammen.

## Fernseher, Tastatur und Barrierefreiheit

Dieselbe APK läuft auf Android TV, TV-Boxen und Fire TV. Dort bleibt der Bildrand frei, die Schrift ist größer, und das Steuerkreuz genügt für alles; das gewählte Element hat einen hellen Rahmen. An einem echten Fernseher ist das noch nicht erprobt.

- **Tasten:** Wiedergabe, Pause, Sender, Ziffern, Programm, Info und die vier Farbtasten funktionieren sofort, ebenso Tastaturen, Gamepads und Mäuse. Einstellungen → **Tastenbelegung** gibt jeder Taste eine andere Aufgabe; F1 oder `?` zeigt alle Kürzel.
- **Startbildschirm:** Angefangene Videos erscheinen unter „Weiterschauen“. Übergeben werden nur Titel und Position, nie Adressen oder private Videos, und bei eingeschalteter App-Sperre gar nichts.
- **Lange Adressen:** Formulare bieten **Am Handy eingeben** an. Ein Handy im selben Netz scannt einen QR-Code und füllt das Formular aus. Die Seite funktioniert einmal, nur solange das Fenster offen ist, und ist nicht verschlüsselt.
- **Start:** Live-TV kann beim Öffnen von Kadr mit dem letzten Sender beginnen, bis Android 9 auch beim Einschalten des Geräts.
- **Vorlesen und große Schrift:** Bedienelemente, Zustände und Zeitleiste haben gesprochene Namen, Text bis 200 % wird nicht abgeschnitten, und die Tests prüfen auf jedem gezeichneten Bildschirm Kontrast (WCAG AA) und Tippflächen von 48 dp.

## Privatsphäre

Einstellungen → **Privatsphäre** sperrt die App mit PIN, Fingerabdruck oder Gesicht und öffnet den privaten Bereich. Dessen Videos erscheinen weder in Mediathek und Suche noch in Verlauf, Benachrichtigung oder Sicherung. **Nur ausgeblendete** Dateien bleiben an ihrem Ort und für andere Apps sichtbar. **Verschlüsselte** Kopien (AES-256-GCM, Schlüssel im Android Keystore) kann nur Kadr lesen; das Original wird erst nach geprüfter Kopie und Rückfrage gelöscht. Eine Deinstallation vernichtet verschlüsselte Kopien.

## Filme, Serien und Verlauf

Die Ansicht **Filme und Serien** ordnet Dateien nach dem, was ihr Name verrät. NFO-Dateien und Poster neben den Videos haben Vorrang. Sprachen für Ton und Untertitel und die Regel für ihre Anzeige stehen unter Einstellungen → Untertitel. Einstellungen → Verlauf zeigt, was wann angesehen wurde; der Inkognito-Modus zeichnet nichts auf.

Drei Dienste sind freiwillig und aus, bis unter Einstellungen → Online-Dienste ein eigener Schlüssel eingetragen ist: **TMDB** (Poster, Beschreibungen, Bewertungen, auf Wunsch auch für Filme und Serien aus TV-Quellen), **OpenSubtitles** (Suchen und Laden) und **Trakt** (Gesehenes und Fortschritt). Kadr enthält keine Schlüssel, speichert eigene verschlüsselt und nennt vor der ersten Übertragung, was gesendet wird. Dieses Produkt nutzt die TMDB-API, wird aber von TMDB weder unterstützt noch zertifiziert.

## Wiedergabe

| Aktion | Wo zu finden |
| --- | --- |
| Spulen | Zeitleiste, horizontales Wischen, Doppeltippen am Rand oder Pfeiltasten (Sprungweite einstellbar) |
| Pause | Mittlere Taste, Doppeltippen in der Mitte, Leertaste |
| Feinspulen | Beim Wischen den Finger nach oben schieben |
| Helligkeit und Lautstärke | Vertikales Wischen links beziehungsweise rechts |
| Zoom, schneller abspielen | Zwei Finger; gedrückt halten |
| Geschwindigkeit von 0,25× bis 4× | Geschwindigkeitstaste unten |
| Tonspuren, 10-Band-Equalizer mit eigenen Profilen, Verstärkung bis 200 %, Nachtmodus, Balance, Mono, Durchleiten, Tonversatz (auch je Bluetooth-Gerät) | Schallwellensymbol |
| Untertitel im Video oder aus Dateien, zweite Untertitelspur, Abgleich auf 10 ms, Bildrate, Aussehen, Online-Suche | CC-Taste. Dateien bis 8 MiB, zum Beispiel SRT, ASS, SSA und VTT; gleichnamige Dateien neben dem Video werden von selbst gefunden |
| Skalierung, eigene Seitenverhältnisse, Balken abschneiden, Farben, Drehen, Spiegeln, Deinterlacing, Berührungssperre | Untere Leiste |
| Bild-in-Bild | Fenstersymbol oben oder beim Verlassen der App, sofern das Gerät die Funktion unterstützt |
| Lesezeichen, Kapitel, Vor- und Abspann, Mischen, Wiederholung, Sleeptimer, Hintergrundton, Medieninfo, Statistik, Screenshot und Kindersperre | Menü „Mehr“ |
| Abschnitt wiederholen | Im Menü „Mehr“ Punkt A und dann B setzen. Erneutes Antippen hebt die Schleife auf. Der Abschnitt lässt sich ohne Neukodierung als Clip speichern |
| Hardware- oder Softwaredecodierung | „Mehr“ → „Decoder“. Scheitert die Hardware, wechselt Kadr selbst zu Software |
| Bildwiederholrate passend zum Video | Einstellungen → „Wiedergabe“. Was dafür und für HDR gilt: [docs/hdr.md](docs/hdr.md); an einem HDR-Bildschirm noch nicht erprobt |

Die Einstellungen öffnet die Leiste am unteren Rand (im Querformat seitlich); sie lassen sich durchsuchen. Dort liegen Sprache, Sprungweite (5 bis 60 Sekunden), Standardwerte für Geschwindigkeit, Bildformat und Decoder, Neuverbindungsversuche, Fortsetzen, Hintergrundton, Sortierung und das Zurücksetzen. Mit „Pro Video merken“ behält Kadr außerdem Spuren, Versatz, Bildformat und Geschwindigkeit für jedes Video.

Die Position wird beim Pausieren, beim Wechsel zwischen Videos und regelmäßig während der Wiedergabe gespeichert. Die letzten 2 % gelten als Ende. Videos desselben Ordners folgen in natürlicher Reihenfolge; die nächste Folge wird mit einem Countdown angekündigt. Hintergrundton ist standardmäßig ausgeschaltet. Die Wiedergabe lässt sich über die Systembenachrichtigung und Medientasten steuern.

Bricht ein Netzwerkstream ab, verbindet sich Kadr mit wachsendem Abstand von selbst neu und erklärt nach einer einstellbaren Zahl erfolgloser Versuche (Standard: fünf) das Problem. Als live gelten Streams ohne bekannte Dauer; für sie wird keine Position gespeichert. Anrufe pausieren die Wiedergabe, danach geht es weiter, sofern nicht selbst pausiert wurde.

### Sicherung

Einstellungen → Sicherung speichert Einstellungen, Verlauf, Favoriten, Lesezeichen, Ordner, Playlists und TV-Quellen in eine Datei und stellt alles oder einzelne Bereiche wieder her, ergänzend oder ersetzend. Adressen, die Zugangsdaten zu enthalten scheinen, kommen nur auf Wunsch und mit einem Passwort verschlüsselt hinein (PBKDF2, AES-256-GCM). Auf einem neuen Gerät dieselben Ordner erneut hinzufügen, damit Android den Zugriff erlaubt.

### Geräteabgleich

Einstellungen → Geräteabgleich hält Handy, Tablet und Fernseher über eine gemeinsame Datei gleich, auf einem eigenen WebDAV-Server oder an einem im Android-Dateidialog gewählten Ort. Ein Kadr-Konto gibt es nicht. Die Datei wird auf dem Gerät mit einem Passwort verschlüsselt (PBKDF2, AES-256-GCM). Enthalten sind TV-Quellen, Favoriten, Sortierung, Fortschritt, Server und Playlists, aber keine Dateien des Geräts. Die spätere Änderung gilt. Alle Regeln stehen in [docs/abgleich.md](docs/abgleich.md).

### Kompatibilität und Daten

Der Player verwendet LibVLC 3.7.8. Die Mediathek erkennt MP4, M4V, MKV, AVI, MOV, WebM, WMV, FLV, MPEG, TS, M2TS, VOB, 3GP, OGV und weitere Formate. Beim Import eines Ordners entscheidet die Dateiendung über die Aufnahme in den Katalog. Ob eine Datei abgespielt werden kann, hängt von Codecs, Profil, Leistung, Unversehrtheit der Datei und dem Zugriff darauf ab. Bei schwierigen Dateien hilft möglicherweise der Softwaredecoder. DRM-geschützte Dienste werden nicht unterstützt ([Begründung](docs/media3.md)). Videos in einem Cloud-Speicher lassen sich über WebDAV oder den Android-Dateidialog öffnen ([Einzelheiten](docs/cloud.md)).

Videos werden über den Systemdialog von Android geöffnet, ohne Leseberechtigung für den gesamten Speicher. Aus einer anderen App geöffnete Dateien müssen eventuell erneut ausgewählt werden. Verlauf, vollständige URLs, Lesezeichen und Playlists werden lokal gespeichert. Keine geheimen Links verwenden. Für eine vertrauliche Verbindung HTTPS wählen. Geöffnete oder geladene Untertitel werden in den App-Speicher kopiert und zusammen mit ihrem Video entfernt. Das Löschen der App-Daten in Android entfernt alle Einstellungen und die Mediathek von Kadr.

Höchstens einmal am Tag fragt Kadr bei GitHub nach der neuesten Version und verweist auf deren Seite. Angaben über Videos oder Nutzung werden nicht gesendet; GitHub sieht aber wie bei jeder Anfrage die IP-Adresse. Abschalten unter Einstellungen → Über.

## Build und Tests

Benötigt werden JDK 17 oder 21, Android SDK Platform 36, Build Tools 35.0.0 und Platform Tools. Das Stammverzeichnis in Android Studio öffnen oder `ANDROID_HOME` setzen und die folgenden Befehle ausführen.

```sh
./gradlew test lintDebug assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Das Debug-APK ist mit einem Testschlüssel signiert. Signierte Versionen entstehen über GitHub Actions, siehe [docs/release.md](docs/release.md). Unter Windows `gradlew.bat` verwenden.

| Testsuite | Befehl |
| --- | --- |
| Kern ohne Android | `./gradlew :core:test` |
| IPTV ohne Android | `./gradlew :iptv:test` |
| Oberfläche, Speicherung, Dienst und Darstellung mit Robolectric | `./gradlew :app:testDebugUnitTest` |
| Decodierung auf einem angeschlossenen Android-Testgerät | `./gradlew :app:connectedDebugAndroidTest` |

Die Gerätetests öffnen synthetische Clips über einen privaten FileProvider des Debug-Builds und prüfen den LibVLC-Zähler decodierter Bilder. Zum erneuten Erzeugen der Clips dient `scripts/samples.sh` mit FFmpeg, libx264, libx265 und libvpx. Die ursprünglichen Testvideos sind bereits im Repository enthalten. Die Bildschirme aus Robolectric werden in `app/build/screens` gespeichert.

## Architektur

- **core** — ein Java-17-Modul ohne Android. `Library` ist für Katalog und Position zuständig, `MediaFiles` für Ordner und fehlende Dateien, `Catalog` für Ansichten und Filter, `Backup` für Sicherungen aus unabhängigen Bausteinen (`BackupPart`), `Playlists` für Sammlungen, `Playback` für Warteschlange und Wiederholungsregeln, `Session` für Übergänge und Speicherung, `Controls` für Gestenberechnung und Untertitelgrenzen.
- **iptv** — ein Java-17-Modul ohne Android. `IptvSource` ist die Schnittstelle für jedes Format, umgesetzt von `M3uSource` und `XtreamSource`; `XmltvGuide` liest Programmdaten, `Http` lädt mit Grenzen herunter. Alles wird als Datenstrom gelesen. In der App ist `Iptv` der Einstiegspunkt für die Bildschirme, und `LiveTv` spielt Sender über denselben `PlaybackService`.
- **app** — Android-Adapter und Oberfläche. `Storage` implementiert die Speicherschnittstellen des Kerns in einem Hintergrundthread auf Basis des SQLite-Schemas in `Database`; `LegacyData` übernimmt die Daten aus Version 0.1.0, `VlcEngine` implementiert `VideoEngine`. `PlaybackService` verwaltet Lebenszyklus, Audiofokus und MediaSession. `Kadr` erzeugt die gemeinsame Mediathek.
- **Erweiterung** — mit einem fehlschlagenden Test im passenden Modul beginnen. Für eine neue Wiederholungsregel zum Beispiel ein Szenario in `PlaybackTest` ergänzen, danach die Umsetzung in `Playback` und den Menüpunkt in `PlaybackMenu`. Einstellungen werden als typisiertes `Setting` in core angelegt und mit einer Zeile in `SettingsCatalog` angezeigt; Suche und Navigation ergeben sich daraus. Schemaänderungen kommen als neuer Schritt in `Database.migrate`. Nur `VlcEngine` und `VlcMedia` kennen LibVLC. Eine andere Video-Engine muss `VideoEngine` implementieren und `MediaEngineContract` bestehen.
- **Übersetzungen** — alle Texte der Oberfläche liegen in `app/src/main/res/values*/strings*.xml`, Englisch ist der Standard. Eine neue Sprache braucht einen Ordner `values-<Code>` mit allen Texten sowie ihren Code in `Preferences.LANGUAGE` und `locales_config.xml`. `StringResourcesTest` listet jeden fehlenden Text mit dem englischen Original auf. Spanisch, Französisch, Italienisch, Polnisch, Türkisch, Ukrainisch und Arabisch sind maschinell übersetzt und noch nicht von Muttersprachlern geprüft.

## Lizenzen

Der Quellcode von Kadr steht unter der [MIT-Lizenz](LICENSE). Für Komponenten Dritter gelten eigene Bedingungen. Die Engine [LibVLC für Android](https://code.videolan.org/videolan/vlc-android) wird über [Maven Central](https://central.sonatype.com/artifact/org.videolan.android/libvlc-all/3.7.8) bezogen. Vor der Weitergabe eines Binär-Builds die Lizenzen der einzelnen nativen Bibliotheken und die Vorgaben zur Bereitstellung ihres Quellcodes prüfen. Bestandteile und offene Fragen stehen in [docs/lizenzen.md](docs/lizenzen.md).
