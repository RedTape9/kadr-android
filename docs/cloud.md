# Videos aus der Cloud

Stand der Prüfung, ob Google Drive, OneDrive und Dropbox eine eigene Anbindung brauchen.

## Was ohne eigene Anbindung geht

| Weg | Anmeldung | Streamen mit Spulen | Nur Lesen | Abmelden |
| --- | --- | --- | --- | --- |
| **WebDAV** (Nextcloud, ownCloud, NAS, viele Speicheranbieter) | Zugang in Kadr eintragen, am besten ein App-Passwort | ja, über Bereichsanfragen | hängt vom Zugang ab; Kadr liest dort, schreibt nur die Abgleichdatei | Server entfernen löscht den Zugang |
| **Android-Dateidialog** mit der App des Anbieters | in der App des Anbieters | hängt von der App ab | ja, Kadr fragt für Videos nur Lesezugriff an | in der App des Anbieters |

Der Dateidialog zeigt jede App, die einen Dokumentanbieter mitbringt. Entscheidend für das Spulen ist, ob sie eine Datei liefert, in der sich springen lässt. Manche Apps laden die Datei zuerst ganz oder liefern nur einen Datenstrom von vorn nach hinten; dann startet das Video spät oder lässt sich nicht spulen. Ganze Ordner bieten einige Cloud-Apps im Dialog nicht an, dann bleiben einzelne Dateien.

**Geprüft mit einer nachgebauten Cloud-App** (`CloudFileTest`, eigene App mit eigenem Prozess, im Emulator):

- Liefert die App eine Datei mit wahlfreiem Zugriff (`openProxyFileDescriptor`, seit Android 8 der vorgesehene Weg), spielt Kadr sie sofort, spult vor und zurück und liest dabei nur die nötigen Teile. Von 200 MB wurde weniger als ein Viertel abgerufen.
- Liefert sie nur einen Datenstrom (`openPipe…`), läuft das Video von vorn nach hinten und Kadr bietet kein Spulen an.

Kadr öffnet jede Datei aus dem Dialog über `openFileDescriptor` und kopiert sie vorher nicht (`VlcEngine`). Ob gestreamt und gespult werden kann, entscheidet damit allein die App des Anbieters.

**Nicht geprüft:** Das Verhalten der heutigen Apps von Google Drive, OneDrive und Dropbox. Dafür braucht es ein echtes Gerät mit angemeldeten Konten. Kurzer Test: Video öffnen → in der Seitenleiste des Dialogs die Cloud wählen → große MKV-Datei öffnen → in die Mitte spulen.

## Abgleich mit den Kriterien aus Issue 30

| Kriterium | Stand |
| --- | --- |
| Anmeldung über die offizielle Seite des Anbieters | über dessen eigene App; Kadr sieht die Zugangsdaten nie |
| Streamen mit Spulen | bei WebDAV ja; im Dateidialog, wenn die App des Anbieters es kann |
| Nur Leserechte | ja |
| Abmelden löscht alle Zugangsschlüssel | Kadr hat keine; bei WebDAV löscht „Server entfernen“ den Zugang |

Ob der Dateidialog für Google Drive, OneDrive und Dropbox **genügt**, ist damit begründet, aber nicht bewiesen: Es hängt am Kurztest oben.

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
