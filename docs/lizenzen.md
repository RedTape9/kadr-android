# Lizenzen

Technische Bestandsaufnahme, **keine Rechtsberatung**. Die rechtliche Prüfung vor einer Veröffentlichung liegt beim Eigentümer.

| Bestandteil | Lizenz | Text in der App |
| --- | --- | --- |
| Kadr | MIT | ja |
| LibVLC für Android 3.7.8 (`libvlc.so`, `libvlcjni.so`, Java-Klassen, Lua-Skripte) | LGPL 2.1 oder neuer | ja |
| Bestandteile innerhalb von `libvlc.so` | verschieden, siehe unten | GPL 2 und LGPL 2.1 |
| AndroidX (RecyclerView, SwipeRefreshLayout und deren Abhängigkeiten), Kotlin-Standardbibliothek | Apache 2.0 | ja |
| XZ for Java 1.10 | 0BSD | ja |

Die Liste folgt aus `./gradlew :app:dependencies --configuration releaseRuntimeClasspath`. Bei neuen Bibliotheken hier und in `AboutSettings` ergänzen.

## LGPL: was Kadr dafür tut

- **Hinweis und Lizenztext:** Einstellungen → Über → Lizenzen.
- **Quellcode:** Verweis auf [vlc-android](https://code.videolan.org/videolan/vlc-android), [libvlcjni](https://code.videolan.org/videolan/libvlcjni) und [vlc](https://code.videolan.org/videolan/vlc). Kadr verwendet das Paket unverändert.
- **Austauschbarkeit:** LibVLC liegt als eigene `.so`-Dateien im APK. Kadr ist quelloffen und lässt sich mit einer anderen Fassung bauen (Zeile `libvlc-all` in `app/build.gradle`). Wegen der Android-Signatur trägt ein so gebautes APK einen anderen Schlüssel.

## Offener Punkt: GPL-Bestandteile in LibVLC

Die Untersuchung der ausgelieferten `libvlc.so` 3.7.8 (alle vier Prozessortypen) zeigt Texte und Funktionen aus **x264**, **libdvdread** und **libdvdcss**. Diese stehen nach Kenntnis des Projekts unter der GPL 2 oder neuer, nicht unter der LGPL. Folgen, die geklärt werden sollten:

1. Für das fertige APK gelten damit vermutlich die Bedingungen der **GPL**. Der Quellcode von Kadr ist öffentlich und die MIT-Lizenz damit verträglich; der Quellcode aller Bestandteile muss aber in genau der verwendeten Fassung verfügbar sein. Ein Verweis auf VideoLAN genügt dafür möglicherweise nicht, eine eigene Kopie der Quellen wäre sicherer.
2. **libdvdcss** entschlüsselt DVDs. Das ist in manchen Ländern rechtlich umstritten. Kadr bietet keine DVD-Laufwerke an, die Bibliothek ist aber enthalten.
3. Codecs wie H.264, HEVC und AAC können unabhängig vom Urheberrecht **Patente** berühren.
4. Ein Ausweg wäre ein eigener LibVLC-Build ohne diese Bestandteile. Das ist aufwendig und hier nicht umgesetzt.

So lässt sich der Befund nachprüfen:

```sh
unzip libvlc-all-3.7.8.aar -d libvlc
strings libvlc/jni/arm64-v8a/libvlc.so | grep -E 'x264 - core|DVDCSS_METHOD|libdvdread'
```
