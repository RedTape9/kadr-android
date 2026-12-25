# Listenformate und Geräte

Kadr erkennt das Format einer Liste an ihrem Inhalt, nicht an Dateiendung oder Content-Type. Das gilt für Webadressen, Dateien und eingefügten Text, auch gepackt als gz, xz oder zip. Einträge ohne Netzadresse (etwa `file://`) werden ausgelassen und gezählt.

| Format | Erkannt an | Übernommen werden |
| --- | --- | --- |
| M3U, M3U8 | alles Übrige | siehe `M3uSource` |
| XSPF | `<playlist>` | `location`, `title`, `image`, `album` (Gruppe), `duration` |
| PLS | `[playlist]` | `FileN`, `TitleN`, `LengthN` |
| ASX | `<asx>` | `title` und die erste Adresse (`ref`) je `entry` |
| JSON | `{` oder `[` | siehe unten |
| HDHomeRun (`lineup.json`) | `[` | `GuideName`, `GuideNumber`, `URL`; Einträge mit `DRM` werden ausgelassen |
| Enigma2-Bouquet | `#NAME`, `#SERVICE` | nur Dienste, die selbst eine Internetadresse nennen |

## JSON-Format

Entweder ein Objekt mit der Liste `channels` oder nur diese Liste. Pflicht ist allein `address` (auch `url`). Filme und Folgen erkennt Kadr wie bei M3U an Dateiendung und Namen (`S01E02`).

```json
{
  "guide": "https://example.org/epg.xml.gz",
  "channels": [
    {
      "name": "Beispiel HD",
      "address": "https://example.org/live/1.m3u8",
      "id": "beispiel.de",
      "number": 1,
      "group": "Nachrichten;HD",
      "logo": "https://example.org/1.png",
      "radio": false,
      "duration": -1,
      "headers": {"User-Agent": "TV", "Referer": "https://example.org/"},
      "catchup": {"mode": "append", "source": "?utc={utc}&lutc={lutc}", "days": 7}
    }
  ]
}
```

- `guide`: Adresse einer XMLTV-Datei oder Liste von Adressen
- `id`: Kennung in den Programmdaten
- `group`: mehrere Gruppen durch Semikolon getrennt
- `duration`: Länge in Sekunden, bei Sendern weglassen

## Archiv (Catch-up)

`CatchupAddress` bildet die Adresse einer vergangenen Sendung. Zeiten stehen für `S` = Beginn, `E` = Ende und `N` = jetzt, in Sekunden seit 1970.

| Art | Adresse |
| --- | --- |
| `default` | `catchup-source` ersetzt die Adresse des Senders |
| `append` | `catchup-source` wird angehängt |
| `shift`, `timeshift` und leere Vorlagen | `?utc=S&lutc=N` wird angehängt |
| `flussonic`, `fs` | `index.m3u8` → `index-S-Dauer.m3u8`, laufend `index-timeshift_abs-S.m3u8`; TS → `timeshift_abs-S.ts` |
| `xc` (Xtream) | `/timeshift/Name/Passwort/Minuten/JJJJ-MM-TT:HH-MM/ID.ts` in der Zeitzone des Servers |

Platzhalter: `{utc}`, `${start}`, `{utcend}`, `${end}`, `{lutc}`, `${now}`, `${timestamp}`, `{duration}`, `{duration:60}`, `{offset:1}`, `{Y}` `{m}` `{d}` `{H}` `{M}` `{S}`, `{utc:YmdHMS}`, `${(b)yyyyMMddHHmmss}`, `${(e)…|UTC}`.

Lässt sich ein Stream nicht spulen, öffnet Kadr die Adresse des gewünschten Zeitpunkts neu.

## Geräte und Portale

| Quelle | Schnittstelle | Bekannte Grenzen |
| --- | --- | --- |
| Stalker, Ministra | `server/load.php` oder `portal.php` | nur mit der zugeteilten MAC-Adresse; keine Seriennummer oder Gerätekennung, manche Portale verlangen sie; kein Archiv |
| Enigma2 | OpenWebif, Streams über Port 8001 | keine Aufnahmen der Box, kein Umwandeln |
| TVHeadend | HTTP-API, `/xmltv/channels` | Profil des Benutzers |
| HDHomeRun | `lineup.json` | ohne Programmdaten; geschützte Sender fehlen |
| FRITZ!Box | `/dvb/m3u/tvhd.m3u`, `tvsd.m3u`, `radio.m3u` | ohne Programmdaten |

**Geprüft ist alles nur mit nachgebauten Antworten, nicht mit echten Geräten, Portalen oder Anbietern und nicht gegen die Originaldokumentation.**
