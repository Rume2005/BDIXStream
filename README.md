# Streamer — CircleFTP BDIX Movie & TV Series Android App

**Streamer** is a fast, native Kotlin + Jetpack Compose + Media3 ExoPlayer Android streaming & downloading app built exclusively for **CircleFTP** (`http://new.circleftp.net/`).

> **Latest Release (`v1.12.0`):**
> [Download Streamer-v1.12.0-release.apk](https://github.com/Rume2005/Streamer/raw/apk-releases/Streamer-v1.12.0-release.apk) (R8-shrunk ~9.8 MB fast-install APK • Android 7.0 – Android 17 • 16 KB page-aligned FFmpeg)

## Key Features

- **Live CircleFTP API Catalog Only**
  - Pulls Movies and TV Series directly from CircleFTP's live API (`http://new.circleftp.net/`) so only titles genuinely available on the server appear in **Home**, **Movies**, **TV Series**, and **Search**.
  - Sort by **Release Year**, **Title**, or **Recently Synced** with a dedicated **Ascending / Descending** toggle right beside Sort, plus full Language/Genre/Year filtering, smooth scrolling marquee titles for long names, and automatic background poster loading.
  - When CircleFTP cannot be reached, Home hides catalog contents and displays **`:(`** with `Error: Circle FTP is not your BDIX server, this app only works for Circle FTP.` while automatically disabling other tabs until reconnected.

- **Top-Left 3-Line "More" Direct Link Browser**
  - Mirrors CircleFTP's Direct Link folder hierarchy (Movies, TV Series, Indian TV Shows, Award Shows, WWE Wrestling, Documentary, Tutorials — strictly excluding Games & Software) with all groups collapsed by default.
  - Handles special characters (`?`, `#`, `:`, `()`, `&`, spaces), dotted folder names, classic video extensions (`.mp4`, `.mkv`, `.avi`, `.divx`, `.vob`, `.ogm`, `.m2ts`, `.webm`, `.mov`, `.m4v`, `.ts`, `.flv`, `.m3u8`), per-episode companion subtitle matching, and automatic alternate-encoding / Direct IP failover.
  - Tap any playable video to auto-copy its direct link, play inside Streamer's built-in player, and automatically record it in **Watch History** with resume progress.

- **Built-in Cinema Player (Media3 ExoPlayer + 16 KB FFmpeg)**
  - **Steady Maximum-Speed Streaming & Exact Seeking:** 4 MB TCP receive buffers, `HTTP/1.1` keep-alive, locked gigabit bandwidth estimation, continuous 45s–180s read-ahead buffering, and `SeekParameters.EXACT` for long-GOP videos — automatically disabling Forward/Backward and seek gestures when a stream is genuinely unseekable.
  - **Software Audio Decoding & Sound Boost (1×–5×):** Plays EAC3 5.1/7.1, AC3, DTS, DTS-HD, TrueHD, AAC, Opus, FLAC, and MP3 smoothly. Starts at **1×** normal volume with an expandable **Sound Boost** picker (`1×`–`5×`) and **Playback Speed** picker (`0.5×`–`2×`).
  - **4-Tab Subtitle Menu (`Tracks` | `Style` | `Sync` | `Position`):** Choose **Black** or **White** subtitle background (automatically pairing White or Black text), tune background transparency smoothly from **0% to 100%**, customize text colour, size (`S`, `M`, `L`, `XL`, `XXL`), and **Edge Shadow** (`On` / `Off`) with live preview; load external subtitles from phone storage; shift timing (`-60s` to `+60s`); and slide vertical position from **lower side (`0%`) to upper side (`100%`)**.
  - **Bottom-Docked Player Controls & Slide-to-Unlock:** Play/Pause, Backward (`-10s`), Forward (`+10s`), **Player Lock** (bottom left, unlocking via bottom **Slide to Unlock**), and **Subtitle** (bottom right) sit cleanly along the bottom dock while **Sound Boost**, **Playback Speed**, **Audio Tracks**, **Aspect Ratio**, and **Cast** stay in the top right.

- **Parallel Downloads & Clickable Progress Notifications**
  - 4-connection parallel HTTP Range segmented engine saves directly into your chosen **Download Folder**.
  - Live notification progress bar (`%`, smoothed `MB/s`, transferred size) — tapping any download notification jumps directly to **Me → Downloads**.
  - Cancelling a download midway aborts all active sockets immediately and deletes the partial file from phone storage.

- **Organized `Me` Tab & Customization**
  - Live CircleFTP Ping & Sync controls, **Downloads**, **Watch History**, **Watch Later**, **Liked Content**, **Settings** (Refresh Rate, System/Light/Dark, AMOLED Pitch Black, Dynamic Theme palettes, Download Folder), **App Info**, and **Builder Info**.

## Building

```bash
./gradlew testDebugUnitTest assembleRelease
```

The minified release APK is output to `app/build/outputs/apk/release/app-release.apk`.
