# Geräteabgleich

Kadr hält Handy, Tablet und Fernseher über **eine gemeinsame, verschlüsselte Datei** gleich. Es gibt kein Kadr-Konto und keinen Kadr-Server. Einrichten unter Einstellungen → Geräteabgleich, auf jedem Gerät mit demselben Speicherort und demselben Passwort.

## Wo die Datei liegt

- auf einem gespeicherten **WebDAV-Server** (Nextcloud, NAS) als `kadr-sync.json` im eingetragenen Ordner, im Heimnetz oder über das Internet, oder
- als **Datei über den Android-Dateidialog**, zum Beispiel in einer Cloud-App oder Netzwerkfreigabe, die Schreiben und dauerhaften Zugriff erlaubt.

Beide Geräte müssen nicht gleichzeitig eingeschaltet sein. Eine direkte Verbindung von Gerät zu Gerät ohne gemeinsamen Speicherort gibt es nicht.

## Was abgeglichen wird

| Bereich | Inhalt |
| --- | --- |
| TV-Quellen | Adresse, Zugangsdaten, Name, Optionen; ohne M3U-Dateien und eingefügte Listen |
| Sender, Filme, Serien | Favoriten, ausgeblendet, eigener Name, Nummer, Reihenfolge, Zeitversatz, Zusammenlegen, eigene Gruppen, Merkliste, Fortschritt |
| Server | alle gespeicherten Server mit Anmeldung |
| Mediathek | Videos mit Netzwerkadresse oder auf Servern: Eintrag, Fortschritt, gesehen, Favorit, Lesezeichen |
| Playlists | normale (ohne lokale Dateien) und dynamische |
| Einstellungen | Sortierung der Mediathek und der Filme |

Gibt es mehrere Profile, gehören Favoriten, Merkliste und Fortschritt der TV-Quellen immer zum ersten. Weitere Profile, Sperren und Aufnahmen bleiben auf ihrem Gerät.

Nicht dabei: Dateien des Geräts, privater Bereich, App-Sperre, eigene Programmquellen (XMLTV) und deren Zuordnung, Reihenfolge der Quellen, Erinnerungen, Downloads, Vor- und Abspannmarken, gemerkte Spuren, übrige Einstellungen.

## Regeln bei Konflikten

Jeder Eintrag zählt für sich: Ein Favorit auf dem Handy und der Fortschritt desselben Films am Fernseher stören sich nicht.

1. **Die spätere Änderung gilt.** Bei gleicher Zeit entscheidet die Kennung des Geräts, damit alle Geräte dasselbe wählen.
2. Die Zeit einer Änderung ist der Moment, in dem Kadr sie bemerkt: spätestens beim Verlassen der App, auch ohne Netz. Beim Fortschritt von Filmen aus TV-Quellen gilt die Uhrzeit des Ansehens.
3. Wer einen Eintrag ändert, den er schon kennt, liegt immer nach dessen letzter Änderung. Eine falsch gehende Uhr gewinnt deshalb nicht auf Dauer.
4. **Entfernen ist auch eine Änderung** und hinterlässt eine Löschmarke. Sie enthält nur eine Prüfsumme und verfällt nach 180 Tagen. Ein Gerät, das länger fort war, kann Entferntes zurückbringen.
5. **Beim ersten Abgleich eines Geräts hat der gemeinsame Stand Vorrang**; was nur auf dem neuen Gerät ist, kommt hinzu. Derselbe WebDAV-Server wird dabei nicht doppelt angelegt.
6. Was ein Gerät nicht übernehmen kann oder will, etwa ein Video, das dort im privaten Bereich liegt, bleibt für die anderen erhalten.
7. Lässt sich etwas nicht lesen, zum Beispiel eine Anmeldung nach einem Verlust des Android-Schlüssels, gilt es nicht als entfernt.

**Bricht das Hochladen ab**, kann auf einfachen Speichern eine halbe Datei zurückbleiben, die kein Gerät mehr lesen kann. Kadr behält deshalb die (verschlüsselte) Fassung, bis sie angekommen ist, erkennt den Rest beim nächsten Mal und schreibt sie fertig (`MendingStore`). Bis dahin melden die anderen Geräte eine beschädigte Datei und ändern nichts.

Schlägt die Einrichtung eines neuen Speicherorts fehl, bleiben der alte und sein Protokoll bestehen.

Schreiben zwei Geräte gleichzeitig, verhindert das die Versionsprüfung des Servers (`ETag`, `If-Match`); Kadr liest dann neu und führt erneut zusammen. Kennt ein Server keine Versionen, wird direkt vor dem Schreiben verglichen. Geht in der kurzen Lücke doch ein Stand verloren, sendet das betroffene Gerät seine Änderungen beim nächsten Mal wieder.

## Verschlüsselung

Dasselbe Verfahren wie bei der Sicherung: Der Schlüssel entsteht mit PBKDF2 (HMAC-SHA-256, 310 000 Runden, neues Salz bei jedem Schreiben) aus dem Passwort, AES-256-GCM verschlüsselt mit einem neuen Zufallswert (Nonce) je Schreibvorgang und erkennt Veränderungen. Art und Version der Datei gehen in die Prüfung ein, eine Sicherung lässt sich also nicht als Abgleichdatei unterschieben. Der Betreiber des Speicherorts sieht Größe und Zeitpunkte, aber keinen Inhalt. Er könnte eine ältere Fassung der Datei zurücklegen; das führt höchstens dazu, dass die Geräte ihre Änderungen erneut senden.

Auf dem Gerät liegt das Passwort verschlüsselt mit dem Android Keystore. Ohne Passwort ist die Datei nicht lesbar; dann auf allen Geräten beenden, die Datei löschen und neu einrichten.

## Technik

`Syncer` (core) vergleicht drei Stände: den gemeinsamen (`SyncDocument`), den eigenen und das Protokoll des letzten Vergleichs (`SyncJournal`, nur Prüfsummen, verschlüsselt in `sync.bin`). Eine Datenbankänderung war dafür nicht nötig. Ein neuer Bereich implementiert `SyncPart` und kommt in die Liste in `DeviceSync`. Unbekannte Eintragsarten neuerer Versionen werden unverändert weitergereicht.

Geprüft mit zwei simulierten Geräten (`SyncTest`, `IptvSyncTest`) und einem lokalen WebDAV-Server (`WebDavFileTest`, `DeviceSyncTest`), **nicht** mit einer echten Nextcloud oder zwei echten Geräten.
