# Kadr

**English** · [Deutsch](README.de.md) · [Русский](README.ru.md)

A video player for Android 8.1 and later. The interface is available in English, German, Spanish, French, Italian, Polish, Turkish, Russian, Ukrainian and Arabic, with no ads, accounts or analytics.

<img src="docs/library.png" width="216" alt="Kadr library"> <img src="docs/player.png" width="470" alt="Video controls in landscape">

## Quick start

1. Tap **Open video** and choose one or more files. Files chosen together form a queue. The folder button adds a folder with its subfolders; Kadr looks for new and deleted files there at every start and when the list is pulled down. The link button opens network addresses (HTTP, HTTPS, RTSP, RTMP, MMS, UDP, RTP).
2. Switch between list, grid and folders on the right above the list; filter and sorting are in the header. Tap the heart to add a video to your favorites. Touch and hold a video to select one or more and add them to a playlist, star them, remove them from the library or start one from the beginning. Removing a video from the library keeps the original file. Files that are gone are marked, not deleted.
3. Open playlists with the list button in the header. Inside a playlist, drag entries by their handle; tapping the handle with a D-pad or screen reader opens a menu instead. Playlists can be renamed, copied, and imported or exported as M3U, XSPF and PLS. A filter can be kept as a dynamic playlist.
4. Kadr also opens videos, links and playlist files from other apps, and accepts shared links and files. Entries of foreign lists lead into the network or to videos already in the library, never to other local files.

## Live TV

Kadr does not include any channels. Under **Live TV**, add your own M3U list (address, file, text or via the share menu) or an Xtream account, a Stalker or Ministra portal with the MAC address your provider assigned, or a FRITZ!Box, HDHomeRun, Enigma2 or TVHeadend device. Lists can also be XSPF, PLS, ASX or [JSON](docs/listenformate.md) (German). Logins are encrypted with the Android Keystore.

- **Finding:** groups, search across channels, programmes, films and series, favorites, own groups and recently watched channels. Touch and hold a channel to change it, or to select several.
- **Watching:** swipe sideways or, in the middle, up and down, use the channel or arrow keys, or type a number. The list button shows channels and programme over the picture. If a stream fails, Kadr tries the next variant.
- **Programme guide:** XMLTV as an address or file, also gz, xz and zip. Many lists bring their own. The calendar button opens a grid of channels and times, also over the running picture.
- **Archive and reminders:** past programmes start from the guide if the provider keeps them. Kadr reminds you of coming programmes, can switch to them, and watches the guide for keywords.
- **Films and series:** details, trailer, progress, watchlist and the next episode automatically.
- **Sources:** update automatically, optionally only on Wi-Fi, with a quality limit, buffer, proxy and udpxy.

[docs/protokolle.md](docs/protokolle.md) (German) lists the supported protocols.

## Network and downloads

**Network** in the navigation opens servers, shares and downloads. Logins are encrypted with the Android Keystore.

- **Servers:** SMB, SFTP, NFS, FTP and WebDAV as well as DLNA, Jellyfin, Emby and Plex. Servers in the local network are found, others are added by address. Matching subtitles next to a video are offered, and whole folders can be added to the library.
- **Progress:** Jellyfin, Emby and Plex learn how far a video was watched, and Kadr continues where another device stopped.
- **Downloads:** a queue with pause and resume, saved to a folder of your choice and on Wi-Fi only by default. Not available for SMB, SFTP and NFS.
- **Other devices:** a button in the player sends the video to a Chromecast once one is found, or to a TV with DLNA. The TV fetches files and HTTP addresses as they are; formats it doesn’t know are refused. Subtitles don’t appear on other devices. This has not been tested with real devices yet.

[docs/protokolle.md](docs/protokolle.md) (German) says what was tested against which servers.

## Appearance

Light, dark, black for AMOLED screens or the same as the device, with a choice of five accent colours (Settings → Appearance). The player stays dark above the video; its menus open at the bottom in portrait and at the side in landscape, so the video stays visible. On tablets and unfolded phones a list and its content are side by side. “Films and series” brings together recognized files of the library and the catalogues of the TV sources.

## Television, keyboard and accessibility

The same APK installs on Android TV, TV boxes and Fire TV. It keeps clear of the edges of the picture, uses larger letters and can be used with a D-pad alone; the focused control has a light frame. None of this has been tried on a real television yet.

- **Keys:** play, pause, channels, digits, guide, info and the four color keys work out of the box, as do keyboards, gamepads and mice. Settings → **Keys and remote control** gives every key another task; F1 or `?` lists all shortcuts.
- **Home screen:** videos left halfway appear under “Continue watching”. Only title and position are handed over, never addresses or private videos, and nothing at all while the app lock is on.
- **Long addresses:** forms offer **Enter on phone**. A phone in the same network scans a QR code and fills in the form. The page works once, only while the window is open, and is not encrypted.
- **Start:** live TV can begin with the last channel when Kadr opens, and up to Android 9 also when the device starts.
- **Screen readers and large text:** controls, states and the timeline have spoken names, text up to 200% is not cut off, and the tests check contrast (WCAG AA) and touch areas of 48 dp on every screen they draw.

## Privacy

Settings → **Privacy** locks the app with a PIN, fingerprint or face and opens the private area. Its videos appear neither in the library nor in search, history, notifications or backups. **Only hidden** files stay where they are, visible to other apps. **Encrypted** copies (AES-256-GCM, key in the Android Keystore) can only be read by Kadr; the original goes only after the copy was checked and you agree. Uninstalling the app destroys encrypted copies.

## Films, series and history

The **Films and series** view groups files by what their names say. NFO files and posters beside the videos come first. Languages for sound and subtitles and the rule for showing them are set under Settings → Subtitles. Settings → History shows what was watched when; incognito mode records nothing.

Three services are optional and off until a key of your own is entered under Settings → Online services: **TMDB** (posters, descriptions, ratings, on request also for films and series of TV sources), **OpenSubtitles** (search and download) and **Trakt** (watched titles and progress). Kadr contains no keys, stores yours encrypted, and says what is sent before anything is sent. This product uses the TMDB API but is not endorsed or certified by TMDB.

## Playback

| Action | Where to find it |
| --- | --- |
| Seeking | Timeline, horizontal swipe, double-tap near the edges or arrow keys; the skip length is set from 5 to 60 seconds |
| Pause | Center button, double-tap in the center, space bar |
| Fine seeking | Slide the finger upwards while swiping |
| Brightness and volume | Vertical swipe on the left and right respectively |
| Zoom, faster playback | Two fingers; press and hold |
| Speed from 0.25× to 4× | Speed button at the bottom |
| Audio tracks, 10-band equalizer with your own profiles, volume up to 200%, night mode, balance, mono, passthrough, audio delay (also per Bluetooth device) | Sound wave icon |
| Subtitles inside the video or from files, a second subtitle, timing to 10 ms, frame rate, appearance, online search | CC button. Files up to 8 MiB, such as SRT, ASS, SSA and VTT; files named like the video are found by themselves |
| Scale, custom aspect ratios, black bar cropping, colors, turning, mirroring, deinterlacing, touch lock | Bottom bar |
| Picture-in-picture | Window icon at the top or when leaving the app, if the device supports it |
| Bookmarks, chapters, intro and credits, shuffle, repeat, sleep timer, background audio, media info, statistics, screenshot and kids mode | “More” menu |
| Repeating a section | In the “More” menu, set point A, then B. Tapping again clears the loop. The section can be saved as a clip without re-encoding |
| Hardware or software decoding | “More” → “Decoder”. If the hardware fails, Kadr switches to software by itself |
| Refresh rate of the display to suit the video | Settings → “Playback”. What applies to this and to HDR: [docs/hdr.md](docs/hdr.md) (German); not yet tested on an HDR display |

Settings open from the bar at the bottom (at the side in landscape) and can be searched. They hold the language, skip length, defaults for speed, scale and decoder, reconnect attempts, resuming, background audio, sorting and a reset. With “Remember per video” on, Kadr also keeps the tracks, sync, scale and speed picked for each video.

The position is saved on pause, when switching videos and periodically while watching. The last 2% count as finished. Videos of the same folder follow in natural order; a countdown announces the next episode. Background audio is off by default. Playback can be controlled from the system notification and with media buttons.

If a network stream breaks off, Kadr reconnects by itself, waiting longer each time, and explains the problem after a number of failed attempts that the settings define (five by default). Live streams are streams without a known length; no position is saved for them. Calls pause playback and it continues afterwards, unless it was paused by hand.

### Backup

Settings → Backup saves settings, history, favorites, bookmarks, folders, playlists and TV sources to a file and restores all or some of them, completing or replacing the present state. Addresses that seem to contain login data are only included on request and encrypted with a password (PBKDF2, AES-256-GCM). On a new device, add the same folders again so that Android grants access.

### Syncing devices

Settings → Sync devices keeps phone, tablet and TV alike through one file, on a WebDAV server of your own or in a place picked with Android's file dialog. There is no Kadr account. The file is encrypted on the device with a password (PBKDF2, AES-256-GCM). Included are TV sources, favorites, order, progress, servers and playlists, but no files of the device. The later change counts. All rules are in [docs/abgleich.md](docs/abgleich.md) (German).

### Compatibility and data

The player uses LibVLC 3.7.8. The library recognizes MP4, M4V, MKV, AVI, MOV, WebM, WMV, FLV, MPEG, TS, M2TS, VOB, 3GP, OGV and other formats. The file extension determines whether a file is included when a folder is imported. Whether it plays depends on its codecs, profile, performance requirements, integrity and access to the file. Try the software decoder for difficult files. DRM-protected services are not supported ([why](docs/media3.md), German). Videos in cloud storage open through WebDAV or Android's file dialog ([details](docs/cloud.md), German).

Videos are opened through the Android system picker, without permission to read the entire storage. Files opened from another app may have to be selected again. History, full URLs, bookmarks and playlists are stored locally. Do not use secret links. Choose HTTPS for a confidential connection. Subtitles that are opened or downloaded are copied into the app storage and removed together with their video. Clearing the app data in Android deletes all Kadr settings and the library.

At most once a day Kadr asks GitHub for the latest version and links to its page. No data about videos or usage is sent, but GitHub sees the IP address, as with every request. Settings → About switches this off.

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

- **core** — a Java 17 module without Android. `Library` handles the catalog and positions, `MediaFiles` folders and missing files, `Catalog` views and filters, `Backup` backups made of independent `BackupPart`s, `Playlists` the collections, `Playback` the queue and repeat rules, `Session` transitions and saving, and `Controls` gesture calculations and subtitle limits.
- **iptv** — a Java 17 module without Android. `IptvSource` is the interface for every format, implemented by `M3uSource` and `XtreamSource`; `XmltvGuide` reads programme guides, `Http` downloads with limits. Everything is streamed. In the app, `Iptv` is the entry point for the screens, and `LiveTv` plays channels through the same `PlaybackService`.
- **app** — Android adapters and the interface. `Storage` implements the stores of the core on a background thread, using the SQLite schema in `Database`; `LegacyData` imports the data of version 0.1.0, `VlcEngine` implements `VideoEngine`. `PlaybackService` manages the lifecycle, audio focus and MediaSession. `Kadr` creates the shared library.
- **Extending** — start with a failing test in the relevant module. For a new repeat policy, for example, add a scenario to `PlaybackTest`, then the implementation to `Playback` and a menu item to `PlaybackMenu`. Settings are declared as a typed `Setting` in core and shown by one line in `SettingsCatalog`; search and navigation follow from that. Schema changes go into a new step in `Database.migrate`. Only `VlcEngine` and `VlcMedia` know LibVLC. Another video engine has to implement `VideoEngine` and pass `MediaEngineContract`.
- **Translations** — all interface text lives in `app/src/main/res/values*/strings*.xml`, with English as the default. To add a language, add a `values-<code>` folder with the complete set of strings and its code to `Preferences.LANGUAGE` and `locales_config.xml`. `StringResourcesTest` lists every missing text with its English original. Spanish, French, Italian, Polish, Turkish, Ukrainian and Arabic are machine translations that native speakers have not reviewed yet.

## Licenses

The Kadr source code is distributed under the [MIT license](LICENSE). Third-party components have their own terms. The [LibVLC for Android](https://code.videolan.org/videolan/vlc-android) engine is supplied through [Maven Central](https://central.sonatype.com/artifact/org.videolan.android/libvlc-all/3.7.8). Before distributing a binary build, check the licenses of the specific native libraries and the requirements for providing their source code. The parts and open questions are listed in [docs/lizenzen.md](docs/lizenzen.md) (German).
