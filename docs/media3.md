# Media3 als zweite Engine für geschützte Streams

**Entscheidung: vorerst nicht übernehmen.** Der Prototyp zeigt, dass es geht. Er bleibt deshalb als Gerätetest erhalten und kommt nicht ins APK.

## Was der Prototyp zeigt

`Media3Engine` (nur in `app/src/androidTest`) setzt `VideoEngine` mit ExoPlayer 1.8.0 um und läuft gegen dieselben Vertragstests wie LibVLC.

| Prüfung | Ergebnis |
| --- | --- |
| Offizieller Widevine-Teststream von Google (`Media3EngineTest.officialWidevineSamplePlays`) | spielt im Emulator mit Android 15 und Google-Diensten; wird bei Android 8.1 übersprungen, weil dieser Emulator kein Widevine hat |
| ClearKey mit Schlüssel aus der Liste (`clearKeyFromTheListOpensTheStream`) | spielt im Emulator mit Android 8.1 und 15 |
| `inputstream.adaptive.license_type` und `license_key` aus `#KODIPROP` | werden von `Protection` gelesen: Widevine mit Adresse und Kopfzeilen, ClearKey mit Schlüsselpaaren oder Adresse |
| Wiedergabe, Spulen, Tempo, Lautstärke, Spurwahl, Statistik, mehrere Engines | Vertrag erfüllt |
| Ton- und Untertitelversatz, Equalizer, Ton- und Bildbearbeitung, Aufnahme, Kapitel | kann der Prototyp nicht; die Tests werden übersprungen |

Die App selbst wertet die Lizenzangaben nicht aus. PlayReady und Lizenzserver mit eigenem Anfrageformat fehlen auch im Prototyp.

## Warum nicht übernehmen

1. **Der Nutzen ist nicht belegt.** Es gibt kein legal abonniertes Angebot, mit dem sich das prüfen ließe. Große Dienste geben Lizenzen nur an ihre eigenen Apps aus.
2. **Es wäre ein zweiter Player.** Aufnahme, Bild- und Tonbearbeitung, Versatz, Kapitel, Netzwerkquellen (SMB, SFTP, NFS, FTP) und die Ausgabe auf Chromecast laufen über LibVLC. Bei geschützten Streams fehlten sie, und jede neue Player-Funktion müsste zweimal gebaut und geprüft werden.
3. **Das APK würde wachsen.** Die nötigen Media3-Bibliotheken sind als AAR zusammen 3,2 MB groß, dazu kommt Guava. Heute wächst es um nichts: Im Release-APK kommt `androidx/media3` nicht vor.
4. **Schutzstufen hängen vom Gerät ab.** Ohne Widevine L1 liefern Anbieter oft nur niedrige Auflösung. Das lässt sich im Emulator nicht prüfen.

Deshalb gibt es auch **keine automatische Wahl der Engine und keine Einstellung dafür**. Beides ergäbe nur mit einer zweiten Engine in der App einen Sinn.

## Wann neu entscheiden

Wenn ein konkretes, selbst abonniertes Angebot mit Widevine oder ClearKey in einer Senderliste vorliegt. Dann in dieser Reihenfolge:

1. Abo-Stream mit dem Prototyp öffnen, auf dem eigenen Gerät.
2. `Protection` nach `iptv` verschieben, Lizenzangaben verschlüsselt mit der Quelle speichern.
3. `Media3Engine` in die App nehmen und nur für Streams mit Lizenzangabe wählen, sonst LibVLC; von Hand umstellbar.
4. Funktionen, die fehlen, über `Capability` ausblenden. Das ist im Player schon vorgesehen.

## Kein Umgehen von Kopierschutz

Geschützte Streams öffnet der Prototyp nur über `MediaDrm` von Android und den Lizenzserver, den der Anbieter nennt. Er liest keine Schlüssel aus Streams und speichert nichts Entschlüsseltes. ClearKey-Schlüssel stammen ausschließlich aus der Liste.

## Nachstellen

```sh
./gradlew connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=dev.kadr.Media3EngineTest \
  -Pandroid.testInstrumentationRunnerArguments.widevine=true
```

Der Widevine-Test braucht das Internet und ein Gerät mit Widevine; ohne `widevine=true` wird er übersprungen. Der nächtliche Lauf führt ihn mit aus. `scripts/clearkey.py` erzeugt den verschlüsselten Testclip neu; der Schlüssel ist Teil des Tests und kein Geheimnis.
