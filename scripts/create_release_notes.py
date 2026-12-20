#!/usr/bin/env python3
import os

def main():
    os.makedirs("dist", exist_ok=True)
    notes = """## 🎵 SOREX / Swarix Music Player v3.8 (Responsive UI, Working Audio Themes & EQ, Zero Ghost Touches & Error-Free Playback)

Developed & Maintained by **[Ritik Kumar](https://ritikkumarai.vercel.app/)**

---

### 📥 Direct Device Downloads:

| Platform | Download Link | File Type | Description |
| :--- | :--- | :--- | :--- |
| 📱 **Android** | [**swarix.apk**](https://github.com/RitikkumarAI/swarix/releases/download/v3.8/swarix.apk) | `.apk` | Official installable production APK |
| 💻 **Mac (macOS)** | [**swarix.dmg**](https://github.com/RitikkumarAI/swarix/releases/download/v3.8/swarix.dmg) | `.dmg` | Native Apple macOS Disk Image (Swarix.app + Drag-to-Applications) |
| 🖥️ **Windows** | [**swarix.exe**](https://github.com/RitikkumarAI/swarix/releases/download/v3.8/swarix.exe) | `.exe` | Self-extracting Windows installer |
| 🍏 **iOS (iPhone/iPad)** | [**swarix-ios.mobileconfig**](https://github.com/RitikkumarAI/swarix/releases/download/v3.8/swarix-ios.mobileconfig) | `.mobileconfig` | Apple WebClip configuration profile |
| 📦 **Mac Archive** | [**Swarix-for-Mac.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.8/Swarix-for-Mac.zip) | `.zip` | Portable Mac bundle with Swarix.app |
| 📦 **Windows Archive** | [**Swarix-for-Windows.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.8/Swarix-for-Windows.zip) | `.zip` | Portable Windows bundle |
| 🌐 **Web Player (Any OS)** | [**Open Web Player**](https://ritikkumarai.github.io/swarix/) | Web / PWA | Instant browser playback & PWA |

---

### ✨ What's New in v3.8:
1. 🎛️ **Working Audio Themes, EQ Presets & Studio Soundstage**:
   - Fixed `EqualizerHelper` atomic DSP attachment across audio session lifecycles, recalibrated anti-clipping headroom so presets (`Dolby Atmos Spatial`, `Concert Hall Live`, `8K Ultra Studio Master`, `Bass Heavy`, `Pure Vocals`, `EDM Party`, `Jazz`) deliver rich audible tonal shaping, made all Equalizer preset chips 1-tap clickable directly from bypassed mode, and synced all 7 Studio Soundstage carousel cards cleanly.
2. 👆 **Eliminated Ghost & Accidental Touches**:
   - Added pointer-event barriers blocking background tab bleed-through whenever any SubScreen (`Now Playing`, `Equalizer`, `Lyrics`, `Queue`, etc.) is open, replaced raw-pixel swipe triggers on `MiniPlayer` & vinyl stage with density-scaled touch-slop filtering so scrolling never skips/changes volume by accident, and fixed `RotaryKnob` drag jump bugs.
3. ⚡ **Lag-Free Smooth Rendering & Zero ANRs**:
   - Isolated 500ms playback progress ticks inside lightweight child composables (`MiniPlayerProgressBar`, `NowPlayingProgressSection`, `NowPlayingLiveLyricsLines`, `LyricsSynchronizedList`), paused idle/paused infinite transitions, downsampled `NowPlayingScreen` backdrop blur, fixed `openPlaylist` Room Flow leak, debounced Search ranking, and throttled startup portrait pre-fetching.
4. 🛡️ **Error-Free Playback & Background Workers**:
   - Eliminated the `_320 -> _160 -> _320` bitrate retry loop in `PlayerManager`, prevented paused cold-start track restores from auto-playing or throwing error storms when offline, added curated catalog biography fallback in `ArtistViewModel`, cleaned stale static mock downloads in `DownloadsScreen`, and fixed `ProactiveCachingWorker` / `MetadataEnrichmentWorker` / `RoomToFirestoreSyncWorker`.
"""
    with open("dist/RELEASE_NOTES.md", "w") as f:
        f.write(notes)
    print("Created dist/RELEASE_NOTES.md successfully.")

if __name__ == "__main__":
    main()
