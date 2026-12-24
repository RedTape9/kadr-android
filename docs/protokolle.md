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
