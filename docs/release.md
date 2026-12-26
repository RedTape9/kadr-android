# Eine Version veröffentlichen

Der Workflow [release.yml](../.github/workflows/release.yml) baut, signiert und veröffentlicht eine Version, sobald auf `main` ein `versionName` steht, zu dem es noch kein Release gibt. **Ohne die vier Secrets unten veröffentlicht er nichts**; er endet dann erfolgreich mit einem Hinweis.

## Einmalig: Schlüssel erzeugen und hinterlegen

Android installiert ein Update nur, wenn es mit demselben Schlüssel signiert ist wie die installierte App. Geht der Schlüssel verloren, müssen alle die App deinstallieren und verlieren dabei Mediathek, Einstellungen und verschlüsselte private Videos. Er darf deshalb nie verloren gehen und nie ins Repository.

1. Auf dem eigenen Rechner (JDK nötig) erzeugen. Das Kennwort wird abgefragt; ein langes, zufälliges verwenden:

   ```sh
   keytool -genkeypair -v -keystore kadr-release.jks -storetype PKCS12 \
     -alias kadr -keyalg RSA -keysize 4096 -validity 10950
   ```

   Bei PKCS12 gilt dasselbe Kennwort für Datei und Schlüssel.

2. `kadr-release.jks` und das Kennwort an zwei getrennten Orten sichern, zum Beispiel im Passwortmanager und auf einem Datenträger, der nicht am Rechner hängt.

3. Die Datei als Text ausgeben:

   ```sh
   base64 -w0 kadr-release.jks > kadr-release.txt     # Linux
   base64 -i kadr-release.jks -o kadr-release.txt     # macOS
   ```

   ```powershell
   [Convert]::ToBase64String([IO.File]::ReadAllBytes("$pwd\kadr-release.jks")) | Set-Content kadr-release.txt
   ```

4. Auf GitHub unter **Settings → Secrets and variables → Actions → New repository secret** anlegen:

   | Name | Inhalt |
   | --- | --- |
   | `KADR_KEYSTORE_BASE64` | Inhalt von `kadr-release.txt` |
   | `KADR_KEYSTORE_PASSWORD` | Kennwort der Datei |
   | `KADR_KEY_ALIAS` | `kadr` |
   | `KADR_KEY_PASSWORD` | dasselbe Kennwort |

5. `kadr-release.txt` löschen.

**Achtung:** Sobald alle vier Secrets vorhanden sind, veröffentlicht der nächste Push auf `main` die dort eingetragene Version. Das ist zurzeit 0.1.1. Vorher [docs/lizenzen.md](lizenzen.md) lesen.

**Schutz des Schlüssels:** Der Workflow läuft nur auf `main`, nie für Pull Requests. Die Secrets bekommt allein der Schritt, der signiert; die Schlüsseldatei liegt außerhalb des Projekts und wird danach gelöscht. Schreibrechte hat nur ein eigener Job, der weder den Schlüssel kennt noch Code des Projekts ausführt. Wer nach `main` schreiben darf, könnte den Workflow ändern; ein Schutz des Zweigs `main` ist deshalb sinnvoll.

## Jede Version

1. In `app/build.gradle` `versionCode` um eins erhöhen und `versionName` setzen (nur Zahlen und Punkte, zum Beispiel `0.3.0`).
2. In `CHANGELOG.md`, `CHANGELOG.de.md` und `CHANGELOG.ru.md` einen Abschnitt `## 0.3.0` mit Stichpunkten ergänzen. `scripts/changelog.sh` zeigt das Ergebnis und meldet fehlende Sprachen; die CI prüft es ebenfalls.
3. Nach `main` übernehmen. Der Workflow testet, baut, prüft die Signatur und legt das Release `v0.3.0` an. Ist `versionCode` nicht höher als beim letzten Release, bricht er ab, weil Android das Update ablehnen würde.

Von Hand starten: **Actions → Release → Run workflow** auf `main`. Schlägt das Veröffentlichen fehl, darf der Lauf wiederholt werden, solange es kein Release zu der Version gibt.

## Welche Datei ist wofür?

| Datei | Zweck |
| --- | --- |
| `…-arm64-v8a.apk` | fast alle Handys ab etwa 2017 und viele neuere Fernseher |
| `…-armeabi-v7a.apk` | ältere Geräte und viele Fernseher und TV-Sticks |
| `…-x86_64.apk`, `…-x86.apk` | Emulatoren, manche Chromebooks |
| `…-universal.apk` | läuft überall, dafür rund viermal so groß |
| `….aab` | nur für einen Store wie Google Play, nicht direkt installierbar |
| `SHA256SUMS` | Prüfsummen |

Das bisherige Debug-APK hat eine andere Signatur. Beim ersten Umstieg muss es deinstalliert werden; vorher eine Sicherung anlegen (Einstellungen → Sicherung) und private Videos wieder freigeben.

## Prüfen ohne Schlüssel

`./gradlew assembleRelease -PperAbi` baut lokal dieselben APKs mit dem Debug-Schlüssel. Die CI baut die Release-Variante bei jedem Pull Request.

Der Code wird bewusst nicht mit R8 verkleinert: Er macht rund 2 MB eines etwa 27 MB großen APKs aus, LibVLC greift aus nativem Code auf Java-Klassen zu, und die Gerätetests laufen nur mit der Debug-Variante. Der Gewinn wiegt das Risiko eines Fehlers, der erst im Release auffällt, nicht auf.

## Update-Hinweis

Die App fragt höchstens einmal am Tag `releases/latest` der öffentlichen GitHub-Schnittstelle ab und weist je Version einmal auf die Release-Seite hin. Sie lädt und installiert nichts. Entwürfe und Vorabversionen werden nicht gemeldet. Abschaltbar unter Einstellungen → Über.
