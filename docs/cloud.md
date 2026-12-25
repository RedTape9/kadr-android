# Videos aus der Cloud

Stand der Prüfung, ob Google Drive, OneDrive und Dropbox eine eigene Anbindung brauchen.

## Was ohne eigene Anbindung geht

| Weg | Anmeldung | Streamen mit Spulen | Nur Lesen | Abmelden |
| --- | --- | --- | --- | --- |
| **WebDAV** (Nextcloud, ownCloud, NAS, viele Speicheranbieter) | Zugang in Kadr eintragen, am besten ein App-Passwort | ja, über Bereichsanfragen | hängt vom Zugang ab; Kadr liest dort, schreibt nur die Abgleichdatei | Server entfernen löscht den Zugang |
| **Android-Dateidialog** mit der App des Anbieters | in der App des Anbieters | hängt von der App ab | ja, Kadr fragt für Videos nur Lesezugriff an | in der App des Anbieters |

Der Dateidialog zeigt jede App, die einen Dokumentanbieter mitbringt. Entscheidend für das Spulen ist, ob sie eine Datei liefert, in der sich springen lässt. Manche Apps laden die Datei zuerst ganz oder liefern nur einen Datenstrom von vorn nach hinten; dann startet das Video spät oder lässt sich nicht spulen. Ganze Ordner bieten einige Cloud-Apps im Dialog nicht an, dann bleiben einzelne Dateien.

**Nicht geprüft:** Das Verhalten der heutigen Apps von Google Drive, OneDrive und Dropbox. Dafür braucht es ein echtes Gerät mit angemeldeten Konten. Kurzer Test: Video öffnen → in der Seitenleiste des Dialogs die Cloud wählen → große MKV-Datei öffnen → in die Mitte spulen.

## Warum es keine eigene Anmeldung gibt

Alle drei Anbieter verlangen für die Anmeldung über ihre Seite eine **registrierte Anwendung**. Das kann nur der Eigentümer tun, weil er dabei Bedingungen annimmt und als Verantwortlicher auftritt:

- **Google Drive:** Client-ID für Android, gebunden an Paketname und Prüfsumme des Signaturschlüssels. Lesezugriff auf alle Dateien (`drive.readonly`) gilt als eingeschränkter Bereich; für andere Nutzer verlangt Google eine Überprüfung, die Kosten verursachen kann.
- **OneDrive:** Anwendung in Microsoft Entra, Bereich `Files.Read`.
- **Dropbox:** App in der App Console, Bereiche `files.metadata.read` und `files.content.read`; über einer Nutzergrenze ist eine Freigabe nötig.

Eine Client-ID ist bei PKCE kein Geheimnis und dürfte im Repository stehen. Ohne eine echte lässt sich aber nichts anmelden und nichts prüfen; ein Knopf ohne Funktion wäre irreführend. Deshalb ist nichts davon eingebaut.

## Empfehlung

1. WebDAV und Dateidialog als unterstützte Wege nennen. Für die meisten reicht das.
2. Den Kurztest oben auf dem eigenen Handy machen.
3. Nur wenn er schlecht ausfällt: zuerst **Dropbox oder OneDrive** registrieren (geringster Aufwand). Der Platz im Code steht fest: eine `Source` je Anbieter im Modul `sources`, Anmeldung mit PKCE im Browser, Zugangsschlüssel im `SecretStore`, Abmelden widerruft und löscht sie. Spulen, Untertitel, Mediathek und Downloads funktionieren dann wie bei den vorhandenen Servern.
