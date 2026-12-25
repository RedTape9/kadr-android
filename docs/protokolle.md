# Streamprotokolle

Stand: LibVLC 3.7.8 (`org.videolan.android:libvlc-all`). Die Spalte „LibVLC“ beruht auf einer Durchsicht der mitgelieferten `libvlc.so` (arm64): Welche Module und welche FFmpeg-Protokolle sind tatsächlich eingebaut? `Protocols` im Modul `core` bildet diese Tabelle ab.

„Automatisch getestet“ bedeutet, dass Erkennung und Weitergabe an die Engine durch Tests abgedeckt sind. **Mit echten Sendern wurde bisher keines der Protokolle geprüft.**

| Protokoll | Adresse | LibVLC | In Kadr | Automatisch getestet |
| --- | --- | --- | --- | --- |
| HTTP, HTTPS (MPEG-TS und andere) | `http://`, `https://` | ja (`access/http`) | abspielbar | ja |
| HLS | `http(s)://….m3u8` | ja (`demux/adaptive`) | abspielbar | nur Adresse |
| MPEG-DASH | `http(s)://….mpd` | ja (`demux/adaptive`) | abspielbar | nur Adresse |
| RTSP | `rtsp://` | ja (`access/live555`) | abspielbar | nur Adresse |
| RTP | `rtp://` | ja (`access/rtp`) | abspielbar, auch Multicast | nur Adresse |
| UDP | `udp://`, `udp://@239.…` | ja (`access/udp`) | abspielbar, auch Multicast | nur Adresse |
| RTMP | `rtmp://`, `rtmpt://` | ja (FFmpeg) | abspielbar | nur Adresse |
| MMS | `mms://`, `mmsh://`, `mmst://` | ja (`access/mms`) | abspielbar | nur Adresse |
| RIST | `rist://` | ja (`access/rist`) | abspielbar | nur Adresse |
| SRT | `srt://` | **nein**, Modul fehlt | Meldung nennt den Grund | ja |
| RTMPS, RTMPE | `rtmps://`, `rtmpe://` | **nein**, FFmpeg-Protokolle fehlen | Meldung nennt den Grund | ja |
| RTSPS | `rtsps://` | **nein** | Meldung nennt den Grund | ja |

DRM-geschützte Streams werden nicht unterstützt.

## Netzwerkeinstellungen

- **Kopfzeilen:** User-Agent und Referer gehen als `:http-user-agent` und `:http-referrer` an die Engine. Für Cookies und andere Kopfzeilen hat LibVLC 3 keine Medienoption (`http-cookies` nimmt nur einen Zeiger auf eine interne Ablage). Kadr meldet beim Abspielen, welche verlangten Kopfzeilen nicht gesendet werden.
- **Qualität:** Die Obergrenze wird als `:preferred-resolution` und `:adaptive-maxheight` gesetzt und gilt für Streams mit mehreren Stufen. Hat ein Sender mehrere Varianten, wird die beste erlaubte zuerst gewählt. WLAN und getaktete Verbindungen haben eigene Grenzen.
- **Proxy je Quelle:** Listen und Programmdaten laufen über den Proxy. Für die Wiedergabe wird er als `:http-proxy` übergeben; ob LibVLC ihn bei jedem HTTP-Stream beachtet, ist ungeprüft.
- **Multicast:** Während ein Multicast-Stream läuft, hält Kadr einen `MulticastLock`. Ist bei der Quelle eine udpxy-Adresse eingetragen, wird aus `udp://@239.1.2.3:1234` die Adresse `http://<udpxy>/udp/239.1.2.3:1234`.
- **Verbindungen:** Es läuft nie mehr als ein Stream gleichzeitig. Vor dem Umschalten wird der alte geschlossen. Erlaubt eine Quelle nur eine Verbindung, unterbleibt auch die Nachfrage nach der Fehlerursache.

## Netzlaufwerke

Belege: Durchsicht der `libvlc.so` (arm64) aus `libvlc-all:3.7.8`, die auf VLC 3.0.25 beruht. Gefunden wurden die Modulbeschreibungen, die Optionsnamen (`smb-user`, `sftp-pwd` …) und die Quelldateien der eingebauten Bibliotheken. Die Java-Schnittstelle enthält `Media.parseAsync` mit `subItems`, `MediaBrowser`, `MediaDiscoverer`, `RendererDiscoverer` und `Dialog`.

| Protokoll | In LibVLC 3.7.8 | In Kadr | Geprüft |
| --- | --- | --- | --- |
| SMB 2/3 | ja (`access/smb2`, libsmb2) | LibVLC | gegen Samba 4.19, siehe unten |
| SMB 1 | ja (libdsm), nur mit `smb-force-v1` | nicht angeboten, unsicher | nein |
| SFTP | ja (`access/sftp`, libssh2) | LibVLC | gegen OpenSSH 9.6, siehe unten |
| NFS 3/4 | ja (`access/nfs`, libnfs) | LibVLC | nein, hier war kein Server möglich |
| FTP, FTP mit TLS | ja, liefert aber nur Dateinamen ohne Art und Größe | eigener Client | gegen vsftpd 3.0 (ohne TLS); TLS ungeprüft |
| WebDAV | **nein**, kein `PROPFIND` | eigener Client | gegen Apache 2.4 `mod_dav` |

„Geprüft“ heißt: auf dem Entwicklungsrechner, nicht auf einem Android-Gerät. Für SMB und SFTP lief dort VLC 3.0.20 für Linux mit denselben Medienoptionen, die Kadr setzt (Anmelden, Ordner lesen, abspielen, spulen, Untertitel nachladen). Der SMB-Teil ist dort anders gebaut (libsmbclient statt libsmb2).

- **Anmeldung:** Sie liegt verschlüsselt im `SecretStore` und geht als Medienoption an LibVLC, nie in der Adresse. Lehnt der Server sie ab, fragt LibVLC über `Dialog` nach; daran erkennt Kadr falsche Zugangsdaten.
- **Weiterleitung:** LibVLC kann keine eigenen HTTP-Kopfzeilen senden. Inhalte von WebDAV und FTP reicht deshalb ein kleiner Server auf `127.0.0.1` weiter (`Relay`). Seine Adressen enthalten einen Zufallswert statt der Anmeldung.
- **In der Mediathek** steht `kadr://<Server>/<Pfad>`. Wie das Video erreichbar ist, klärt `SourceEngine` direkt vor dem Abspielen.
- **Suche im Heimnetz:** mDNS über `NsdManager` (SMB, SFTP, FTP, NFS, WebDAV) und NetBIOS über das LibVLC-Modul `dsm-sd`. Beides ist nur auf einem Gerät im Heimnetz prüfbar und bisher ungeprüft.
- **Grenzen:** Ein Server, der nur einen Ed25519-Schlüssel anbietet, wird vom SFTP-Modul abgelehnt. WebDAV beherrscht nur die Anmeldung „Basic“, nicht „Digest“. Zertifikate, denen Android nicht vertraut, werden abgelehnt.

## Medienserver

| Dienst | Zugang | Was geht | Geprüft |
| --- | --- | --- | --- |
| DLNA/UPnP | eigener SSDP- und SOAP-Client | finden, durchsuchen, abspielen | gegen MiniDLNA 1.3.3 |
| Jellyfin | REST, Benutzer und Passwort gegen Token | finden, Bibliotheken, Poster, Fortschritt in beide Richtungen, externe Untertitel | gegen Jellyfin 12.4 |
| Emby | dieselbe Schnittstelle wie Jellyfin | wie Jellyfin | **nein**, nur nachgebaute Antworten |
| Plex | Code auf plex.tv/link, Token je Server | Bibliotheken, Poster, Fortschritt in beide Richtungen, externe Untertitel | **nein**, nur nachgebaute Antworten; nur das Anfordern des Codes lief gegen plex.tv |

„Geprüft“ meint wieder den Entwicklungsrechner. Die geprüften Server liefen dort, abgespielt wurde über `Relay` mit VLC 3.0.20 für Linux.

- **Direkte Wiedergabe:** Kadr fordert immer die Originaldatei an. Bietet ein DLNA-Server mehrere Fassungen, gewinnt die nicht umgewandelte. Eine Umwandlung durch Jellyfin, Emby oder Plex auf Wunsch gibt es noch nicht.
- **Fortschritt:** `ProgressReports` meldet jede gespeicherte Position. Ist der Server nicht erreichbar, bleibt sie in `server_progress` und wird später gesendet. Beim Öffnen gilt die Position des Servers, außer es wartet noch eine eigene Meldung.
- **Adresse gewechselt:** Einen DLNA-Server findet Kadr über seine UUID wieder.

## Downloads

- **Quellen:** WebDAV, FTP, DLNA, Jellyfin, Emby, Plex und Filme aus IPTV-Quellen. SMB, SFTP und NFS fehlen bewusst: LibVLC kann solche Dateien zwar mit `:demux=dump` kopieren, wurde die SFTP-Verbindung im Versuch aber nach 94 MB von 3 GB getrennt, meldete es trotzdem ein normales Ende. Die Dateigröße nennt es nicht, und an einer Stelle fortsetzen kann es auch nicht. Eine abgeschnittene Datei sähe also vollständig aus. Verlässlich ginge es nur mit eigenen Bibliotheken je Protokoll.
- **Anbindung:** Eine neue Quelle braucht nur eine Form in `Origins`, die ohne Adresse und Anmeldung auskommt und zu einem `Location` mit `Content` führt. Die Warteschlange (`Downloads`) kennt nur diese Verweise.
- **Fortsetzen:** `Transfer` fragt nach dem Rest ab der vorhandenen Länge (`Range`, bei FTP `REST`). Hat sich die Datei auf dem Server geändert (ETag, Änderungsdatum), beginnt der Download von vorn. Nach fünf vergeblichen Versuchen ohne Fortschritt bleibt er als fehlgeschlagen stehen und lässt sich von Hand fortsetzen.
- **Im Hintergrund:** Ab Android 14 läuft ein vom Benutzer gestarteter Auftrag (`JobScheduler`, `setUserInitiated`), weil `dataSync`-Dienste ab Android 15 zeitlich begrenzt sind. Davor ist es ein Vordergrunddienst vom Typ `dataSync`.
- **Nicht geladen werden** Abspiellisten (HLS, DASH), DTCP-Inhalte, MP4-Dateien mit Kennzeichen für Verschlüsselung am Dateianfang und Titel, deren Server das Herunterladen untersagt (`CanDownload`).
- **Ungeprüft:** Speicherkarten, Verhalten der Aufträge und Dienste auf echten Geräten.

## Andere Geräte (Chromecast und DLNA)

Alle vier Architekturen der `libvlc.so` 3.7.8 enthalten die Suche (`microdns_renderer`) und die Ausgabe (`stream_out/chromecast`). Kadr nutzt sie über die Fähigkeit `RENDERER` der `MediaEngine`. Der Knopf im Player erscheint erst, wenn ein Gerät gefunden wurde.

| Frage | Ergebnis |
| --- | --- |
| Pause und Spulen | über LibVLC |
| Unbekannte Formate | wandelt LibVLC auf dem sendenden Gerät um; die Rückfrage dazu ist abgeschaltet, stattdessen warnt Kadr bei der Auswahl |
| Untertitel | **nein**, das Chromecast-Modul von VLC 3 verarbeitet nur Bild und Ton; die Taste CC sagt das |
| Lautstärke des Geräts | **nein**, dafür hat das Modul keine Funktion; Tasten und Gesten sagen das |
| DLNA-Fernseher als Ziel | nicht über LibVLC, sondern über Kadr selbst, siehe unten |

**Mit einem echten Chromecast wurde nichts davon geprüft.** Getestet ist nur, dass Kadr die Wiedergabe an derselben Stelle übergibt und zurückholt (mit nachgebauter Engine).

### Fernseher mit DLNA

`Television` (Modul `sources`) steuert den Dienst `AVTransport`, `TvEngine` und `TvPlayback` (Modul `app`) lassen ihn für den Rest der App wie jedes andere Wiedergabegerät aussehen.

- **Übertragung:** Der Fernseher holt das Video von einem kleinen HTTP-Server in Kadr (`Relay`). Er bekommt eine zufällige Adresse, weder die echte noch eine Anmeldung, und nur seine IP-Adresse erhält Antworten. Die Übertragung im Heimnetz ist unverschlüsselt.
- **Formate:** Vorher fragt Kadr mit `GetProtocolInfo`, was der Fernseher abspielt. Umgewandelt wird nichts; Unbekanntes, Abspiellisten (HLS, DASH), RTSP, SMB, SFTP, NFS, Multicast und Quellen mit Proxy werden mit einer Meldung abgelehnt.
- **Steuerung:** Pause, Spulen und Lautstärke (Tasten, Geste, Regler in der Geräteauswahl). Angenommen wird der übliche Bereich von 0 bis 100. Untertitel, Tonspur, Geschwindigkeit und Bildformat gibt es dort nicht.
- **Ungeprüft:** Kein echter Fernseher stand zur Verfügung. Getestet ist gegen einen nachgebauten Renderer.
