# Streamer — CircleFTP BDIX Movie & TV Series Android App

**Streamer** is a fast, native Kotlin + Jetpack Compose + Media3 ExoPlayer Android streaming & downloading app built exclusively for **CircleFTP** (`http://new.circleftp.net/`).

> **Latest Release (`v1.11.0`):**
> [Download Streamer-v1.11.0-release.apk](https://github.com/Rume2005/Streamer/raw/apk-releases/Streamer-v1.11.0-release.apk) (R8-shrunk ~9.8 MB fast-install APK • Android 7.0 – Android 17 • 16 KB page-aligned FFmpeg)

## Key Features

- **Live CircleFTP API Catalog Only**
  - Pulls Movies and TV Series directly from CircleFTP's live API (`http://new.circleftp.net/`) so only titles genuinely available on the server appear in **Home**, **Movies**, **TV Series**, and **Search**.
  - Filter & sort by **Language**, **Genre**, **Release Year**, **Title**, and **Recently Synced**, with automatic background poster loading and smart 6-hour startup sync cooldown.
  - When CircleFTP cannot be reached, Home hides catalog contents and displays **`:(`** with `Error: Circle FTP is not your BDIX server, this app only works for Circle FTP.` while automatically disabling other tabs until reconnected.

- **Top-Left 3-Line "More" Direct Link Browser**
  - Mirrors CircleFTP's Direct Link folder hierarchy (Movies, TV Series, Indian TV Shows, Award Shows, WWE Wrestling, Documentary, Tutorials — strictly excluding Games & Software) with all groups collapsed by default.
  - Handles special characters (`?`, `#`, `:`, `()`, `&`, spaces), dotted folder names, classic video extensions (`.mp4`, `.mkv`, `.avi`, `.divx`, `.vob`, `.ogm`, `.m2ts`, `.webm`, `.mov`, `.m4v`, `.ts`, `.flv`, `.m3u8`), per-episode companion subtitle matching, and automatic alternate-encoding / Direct IP failover.
  - Tap any playable video to auto-copy its direct link, play inside Streamer's built-in player, and automatically record it in **Watch History** with resume progress.

- **Built-in Cinema Player (Media3 ExoPlayer + 16 KB FFmpeg)**
  - **Steady Maximum-Speed Streaming & Exact Seeking:** 4 MB TCP receive buffers, `HTTP/1.1` keep-alive, locked gigabit bandwidth estimation, continuous 45s–180s read-ahead buffering, and `SeekParameters.EXACT` for long-GOP videos — automatically disabling Forward/Backward and seek gestures when a stream is genuinely unseekable.
  - **Software Audio Decoding & 5× Volume Boost:** Plays EAC3 5.1/7.1, AC3, DTS, DTS-HD, TrueHD, AAC, Opus, FLAC, and MP3 smoothly with a live `1× → 2× → 3× → 4× → 5×` soft-limited audio boost processor.
  - **4-Tab Subtitle Menu (`Tracks` | `Style` | `Sync` | `Position`):** Customize **Text Colour** (5 colors), **Subtitle Background** (`Solid Black`, `Dark` 50%, `Light` 25%, `None`), **Text Size** (`S`, `M`, `L`, `XL`, `XXL`), and **Edge Shadow** (`On` / `Off`) with live preview; load external subtitles from phone storage; shift timing (`-60s` to `+60s`); and slide vertical position from **lower side (`0%`) to upper side (`100%`)**.
  - **Bottom-Docked Player Controls & Slide-to-Unlock:** Play/Pause, Backward (`-10s`), Forward (`+10s`), **Player Lock** (bottom left, unlocking via bottom **Slide to Unlock**), and **Subtitle** (bottom right) sit cleanly along the bottom dock while Audio Boost (`1×–5×`), Speed (`0.5×–2×`), Audio Tracks, Aspect Ratio, PiP, and Cast stay in the top right.

- **Max-Speed Parallel Downloads & Clickable Progress Notifications**
  - 4-connection parallel HTTP Range segmented engine (with decoupled single-stream fallback) pins download speeds at full BDIX line rate directly into your chosen folder.
  - Live notification progress bar (`%`, smoothed `MB/s`, transferred size) — tapping any download notification jumps directly to **Me → Downloads**.
  - Cancelling a download midway aborts all active sockets immediately and deletes the partial file from phone storage.

- **Organized `Me` Tab & Customization**
  - Live CircleFTP Ping & Sync controls, **Downloads**, **Watch History**, **Watch Later**, **Liked Content**, **Settings** (Refresh Rate, System/Light/Dark, AMOLED Pitch Black, Dynamic Theme palettes, Download Folder), **App Info**, and **Builder Info**.

## Building

```bash
./gradlew testDebugUnitTest assembleRelease
```

The minified release APK is output to `app/build/outputs/apk/release/app-release.apk`.
