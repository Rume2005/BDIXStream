# BDIXStream — Android BDIX FTP Movie & TV Series Player

**BDIXStream** is a native Kotlin + Jetpack Compose + Media3 ExoPlayer Android application designed for Bangladesh BDIX FTP & media servers.

## Features

- **BDIX Server Auto-Discovery & Details Scanner**
  - Preloaded registry of 25+ Bangladesh BDIX servers (DhakaFlix / SamOnline, Circle FTP, FTPBD, ICC FTP, Discovery FTP, CTG Flix Emby, Takdhum, RoarZone, Wow MovieZone, Tajpata, etc.) plus a toggleable **BDIX Demo Sandbox** for instant testing on any network.
  - Fetches live server details: Online/Offline status, RTT ping latency (`ms`), resolved IP, HTTP/FTP software header (`h5ai`, `Apache`, `nginx`, `Emby/Jellyfin`, `FTP`), server banner/title, discovered root folders, and indexed movie/series counts.
  - Shows your device's **Network & ISP Diagnostics** (Wi-Fi/Ethernet/Mobile, local IP, public IP, ISP name, ASN, Bangladesh BDIX readiness).
  - Supports adding unlimited **custom BDIX URLs** (`http://`, `https://`, `ftp://`, Emby/Jellyfin `:8096`) with optional username/password.

- **Multi-Protocol Crawling & Native FTP Streaming**
  - **h5ai JSON & HTML Indexes** (e.g., DhakaFlix / SamOnline)
  - **Apache / Nginx / Caddy HTTP Directory Listings**
  - **Emby / Jellyfin Media Server API** (direct metadata, seasons, episodes, artwork, and streams)
  - **Native FTP (`ftp://`)** via Apache Commons Net + an embedded **localhost HTTP-to-FTP byte-range streaming proxy** (`FtpLocalHttpProxy`) so ExoPlayer plays and seeks FTP videos smoothly.
  - **HTML Media Portals** via Jsoup.
  - Automatically detects companion subtitle files (`.srt`, `.vtt`, `.ass`) and folder posters.

- **Smart Sorting & Multi-Facet Filtering**
  - Separate **All**, **Movies**, and **TV Series** views (episodes automatically grouped into Seasons & Episodes).
  - Filter by **Language** (English, Hindi, Bangla, Korean, Tamil, Telugu, Japanese, Dual Audio, etc.), **Genre**, **Release Year / Decade**, **Minimum IMDb Rating** (`6.0+`, `7.0+`, `8.0+`, `8.5+`, `9.0+`), **Connected BDIX Server**, **Favorites**, and instant search.
  - Sort by **IMDb Rating** (High→Low / Low→High), **Release Year** (Newest / Oldest), **Language**, **Genre**, **Title**, or **Recently Synced**.
  - Optional metadata enrichment via **TVMaze** (free, no key), **OMDb API** (exact IMDb ratings), and **TMDB API** (HD posters & backdrops).

- **Cinema Video Player (Media3 ExoPlayer)**
  - Fullscreen landscape playback with auto-loaded subtitles, audio/subtitle track picker, speed selector (`0.75x–2.0x`), aspect ratio toggle (`Fit`/`Zoom`/`Fill`), Picture-in-Picture, vertical swipe brightness/volume gestures, double-tap ±10s seek, automatic resume progress, **Next Episode** button for TV Series, and one-tap **Open in External Player (VLC / MX Player)**.

## Building

```bash
./gradlew testDebugUnitTest assembleDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.
