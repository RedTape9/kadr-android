# Kadr

**English** · [Deutsch](README.de.md) · [Русский](README.ru.md)

A video player for Android 8.1 and later. The interface is available in English, German, Spanish, French, Italian, Polish, Turkish, Russian, Ukrainian and Arabic, with no ads, accounts or analytics.

<img src="docs/library.png" width="216" alt="Kadr library"> <img src="docs/player.png" width="470" alt="Video controls in landscape">

## Quick start

1. Tap **Open video** and choose one or more files. Files chosen together form a queue. The folder button adds videos from nested folders. The link button opens HTTP, HTTPS or RTSP.
2. Tap the heart to add a video to your favorites. Touch and hold a video row to add it to a named playlist, remove it from the library or start it from the beginning. Removing a video from the library keeps the original file.
3. Open playlists with the list button in the header. Touch and hold an entry inside a playlist to remove it. You can also play a queue from the current search or favorites without saving a playlist.

## Live TV

Kadr does not include any channels. Under **Live TV**, add your own M3U list (address, file, text or via the share menu) or an Xtream account. Logins are encrypted with the Android Keystore.

- **Finding:** groups, search across channels, programmes, films and series, favorites, own groups and recently watched channels. Touch and hold a channel to change it, or to select several.
- **Watching:** swipe sideways, use the channel or arrow keys, or type a number. The list button shows channels and programme over the picture. If a stream fails, Kadr tries the next variant.
- **Programme guide:** XMLTV as an address or file, also gz, xz and zip. Many lists bring their own.
- **Sources:** update automatically, optionally only on Wi-Fi, with a quality limit, buffer, proxy and udpxy.

[docs/protokolle.md](docs/protokolle.md) (German) lists the supported protocols.

## Network and downloads

**Settings → Network** opens servers, shares and downloads. Logins are encrypted with the Android Keystore.

- **Servers:** SMB, SFTP, NFS, FTP and WebDAV as well as DLNA, Jellyfin, Emby and Plex. Servers in the local network are found, others are added by address. Matching subtitles next to a video are offered, and whole folders can be added to the library.
- **Progress:** Jellyfin, Emby and Plex learn how far a video was watched, and Kadr continues where another device stopped.
- **Downloads:** a queue with pause and resume, saved to a folder of your choice and on Wi-Fi only by default. Not available for SMB, SFTP and NFS.
- **Other devices:** a button in the player sends the video to a Chromecast once one is found. This has not been tested with a real device yet.

[docs/protokolle.md](docs/protokolle.md) (German) says what was tested against which servers.

## Playback

| Action | Where to find it |
| --- | --- |
| Seeking | Timeline, horizontal swipe, double-tap near the edges or arrow keys; the skip length is set from 5 to 60 seconds |
| Pause | Center button, double-tap in the center, space bar |
| Brightness and volume | Vertical swipe on the left and right respectively |
| Speed from 0.25× to 4× | Speed button at the bottom |
| Tracks, equalizer presets and audio offset | Sound wave icon |
| Embedded and external subtitles, time offset | CC button. External files up to 8 MiB, such as SRT, ASS, SSA and VTT |
| Scale, aspect ratio, rotation, touch lock | Bottom bar |
| Picture-in-picture | Window icon at the top, if the device supports it |
| Bookmarks, chapters, shuffle, repeat, sleep timer and background audio | “More” menu |
| Repeating a section | In the “More” menu, set point A, then B. Tapping again clears the loop |
| Hardware or software decoding | “More” → “Decoder” |

Settings open from the last button in the library header and can be searched. They hold the language, skip length, defaults for speed, scale and decoder, reconnect attempts, resuming, background audio, sorting and a reset. With “Remember per video” on, Kadr also keeps the tracks, sync, scale and speed picked for each video.

The position is saved on pause, when switching videos and periodically while watching. The last 2% count as finished. Background audio is off by default. Playback can be controlled from the system notification and with media buttons.

If a network stream breaks off, Kadr reconnects by itself, waiting longer each time, and explains the problem after a number of failed attempts that the settings define (five by default). Live streams are streams without a known length; no position is saved for them. Calls pause playback and it continues afterwards, unless it was paused by hand.

### Compatibility and data

The player uses LibVLC 3.7.8. The library recognizes MP4, M4V, MKV, AVI, MOV, WebM, WMV, FLV, MPEG, TS, M2TS, VOB, 3GP, OGV and other formats. The file extension determines whether a file is included when a folder is imported. Whether it plays depends on its codecs, profile, performance requirements, integrity and access to the file. Try the software decoder for difficult files. DRM-protected services, cloud sync and encrypted storage are not supported.

Videos are opened through the Android system picker, without permission to read the entire storage. Files opened from another app may have to be selected again. History, full URLs, bookmarks and playlists are stored locally. Do not use secret links. Choose HTTPS for a confidential connection. External subtitles are copied to the app cache. Clearing the app data in Android deletes all Kadr settings and the library.

## Building and testing

You need JDK 17 or 21, Android SDK Platform 36, Build Tools 35.0.0 and Platform Tools. Open the root folder in Android Studio, or set `ANDROID_HOME` and run the commands below.

```sh
./gradlew test lintDebug assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The debug APK is signed with a test key. Publishing requires a separate release signature. On Windows, use `gradlew.bat`.

| Suite | Command |
| --- | --- |
| Core without Android | `./gradlew :core:test` |
| IPTV without Android | `./gradlew :iptv:test` |
| Interface, storage, service and Robolectric rendering | `./gradlew :app:testDebugUnitTest` |
| Decoding on a connected Android test device | `./gradlew :app:connectedDebugAndroidTest` |

The device tests open synthetic clips through a private FileProvider in the debug build and check LibVLC's count of decoded frames. To recreate the clips, use `scripts/samples.sh` with FFmpeg, libx264, libx265 and libvpx. The source test videos are already in the repository. Robolectric screens are saved to `app/build/screens`.

## Architecture

- **core** — a Java 17 module without Android. `Library` handles the catalog and positions, `Playlists` the collections, `Playback` the queue and repeat rules, `Session` transitions and saving, and `Controls` gesture calculations and subtitle limits.
- **iptv** — a Java 17 module without Android. `IptvSource` is the interface for every format, implemented by `M3uSource` and `XtreamSource`; `XmltvGuide` reads programme guides, `Http` downloads with limits. Everything is streamed. In the app, `Iptv` is the entry point for the screens, and `LiveTv` plays channels through the same `PlaybackService`.
- **app** — Android adapters and the interface. `Storage` implements `Library.Store` and `Playlists.Store` on a background thread, using the SQLite schema in `Database`; `LegacyData` imports the data of version 0.1.0, `VlcEngine` implements `VideoEngine`. `PlaybackService` manages the lifecycle, audio focus and MediaSession. `Kadr` creates the shared library.
- **Extending** — start with a failing test in the relevant module. For a new repeat policy, for example, add a scenario to `PlaybackTest`, then the implementation to `Playback` and a menu item to `PlayerMenus`. Settings are declared as a typed `Setting` in core and shown by one line in `SettingsCatalog`; search and navigation follow from that. Schema changes go into a new step in `Database.migrate`. Only `VlcEngine` and `VlcMedia` know LibVLC. Another video engine has to implement `VideoEngine` and pass `MediaEngineContract`.
- **Translations** — all interface text lives in `app/src/main/res/values*/strings*.xml`, with English as the default. To add a language, add a `values-<code>` folder with the complete set of strings and its code to `Preferences.LANGUAGE` and `locales_config.xml`. `StringResourcesTest` lists every missing text with its English original. Spanish, French, Italian, Polish, Turkish, Ukrainian and Arabic are machine translations that native speakers have not reviewed yet.

## Licenses

The Kadr source code is distributed under the [MIT license](LICENSE). Third-party components have their own terms. The [LibVLC for Android](https://code.videolan.org/videolan/vlc-android) engine is supplied through [Maven Central](https://central.sonatype.com/artifact/org.videolan.android/libvlc-all/3.7.8). Before distributing a binary build, check the licenses of the specific native libraries and the requirements for providing their source code.
