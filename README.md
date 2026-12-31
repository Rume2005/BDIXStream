# Streamer — CircleFTP BDIX Movie & TV Series Android App

**Streamer** is a fast, native Kotlin + Jetpack Compose + Media3 ExoPlayer Android streaming & downloading app built exclusively for **CircleFTP** (`http://new.circleftp.net/`).

> **Latest Release (`v1.10.0`):**
> [Download Streamer-v1.10.0-release.apk](https://github.com/Rume2005/Streamer/raw/apk-releases/Streamer-v1.10.0-release.apk) (R8-shrunk ~9.8 MB fast-install APK • Android 7.0 – Android 17 • 16 KB page-aligned FFmpeg)

## Key Features

- **Live CircleFTP API Catalog Only**
  - Pulls Movies and TV Series directly from CircleFTP's live API (`http://new.circleftp.net/`) so only titles genuinely available on the server appear in **Home**, **Movies**, **TV Series**, and **Search**.
  - Filter & sort by **Language**, **Genre**, **Release Year**, **Title**, and **Recently Synced**, with automatic background poster loading and smart 6-hour startup sync cooldown.
  - When CircleFTP cannot be reached, Home hides catalog contents and displays **`:(`** with `Error: Circle FTP is not your BDIX server, this app only works for Circle FTP.` while automatically disabling other tabs until reconnected.

- **Top-Left 3-Line "More" Direct Link Browser**
  - Mirrors CircleFTP's Direct Link folder hierarchy (Movies, TV Series, Indian TV Shows, Award Shows, WWE Wrestling, Documentary, Tutorials — strictly excluding Games & Software) with all groups collapsed by default.
  - Tap any playable video (`.mp4`, `.mkv`, `.avi`, `.webm`, `.mov`, `.m4v`, `.ts`, `.flv`, `.m3u8`) to auto-copy its direct link, play inside Streamer's built-in player, and automatically record it in **Watch History** with resume progress.

- **Built-in Cinema Player (Media3 ExoPlayer + 16 KB FFmpeg)**
  - **Steady Maximum-Speed Streaming:** 4 MB TCP receive buffers, `HTTP/1.1` keep-alive, locked gigabit bandwidth estimation, and continuous 45s–180s read-ahead buffering prevent speed drops.
  - **Software Audio Decoding & 3× Volume Boost:** Plays EAC3 5.1/7.1, AC3, DTS, DTS-HD, TrueHD, AAC, Opus, FLAC, and MP3 smoothly with a 1× / 2× / 3× soft-limited audio boost processor.
  - **Tabbed Subtitle Menu (`Tracks` | `Time Sync` | `Position`):** Load external subtitles from phone storage, shift subtitle timing (`-60s` to `+60s`), move vertical position smoothly from the **lower side (`0%`) to the upper side (`100%`)** of the video with live preview, and adjust subtitle size (`60%–200%`).
  - **Player Lock & Slide-to-Unlock:** Middle-left Lock button disables all touch controls, gestures, and system Back; bottom **Slide to Unlock** bar unlocks smoothly.
  - **Playback Controls:** Speed selector (`0.5x–2x`), two-finger pinch zoom (`50%–500%`), external audio picker from phone storage, aspect ratio toggle (`Fit`/`Zoom`/`Fill`), Picture-in-Picture, LAN Cast, vertical volume/brightness gestures, and double-tap `±10s` seek.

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
