#!/usr/bin/env python3
import os

def main():
    os.makedirs("dist", exist_ok=True)
    notes = """## 🎵 SOREX / Swarix Music Player v3.6 (Real Singer Portraits, Full-Length Songs & Zero-Pumping Audio)

Developed & Maintained by **[Ritik Kumar](https://ritikkumarai.vercel.app/)**

---

### 📥 Direct Device Downloads:

| Platform | Download Link | File Type | Description |
| :--- | :--- | :--- | :--- |
| 📱 **Android** | [**swarix.apk**](https://github.com/RitikkumarAI/swarix/releases/download/v3.6/swarix.apk) | `.apk` | Official installable production APK |
| 💻 **Mac (macOS)** | [**swarix.dmg**](https://github.com/RitikkumarAI/swarix/releases/download/v3.6/swarix.dmg) | `.dmg` | Native Apple macOS Disk Image (Swarix.app + Drag-to-Applications) |
| 🖥️ **Windows** | [**swarix.exe**](https://github.com/RitikkumarAI/swarix/releases/download/v3.6/swarix.exe) | `.exe` | Self-extracting Windows installer |
| 🍏 **iOS (iPhone/iPad)** | [**swarix-ios.mobileconfig**](https://github.com/RitikkumarAI/swarix/releases/download/v3.6/swarix-ios.mobileconfig) | `.mobileconfig` | Apple WebClip configuration profile |
| 📦 **Mac Archive** | [**Swarix-for-Mac.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.6/Swarix-for-Mac.zip) | `.zip` | Portable Mac bundle with Swarix.app |
| 📦 **Windows Archive** | [**Swarix-for-Windows.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.6/Swarix-for-Windows.zip) | `.zip` | Portable Windows bundle |
| 🌐 **Web Player (Any OS)** | [**Open Web Player**](https://ritikkumarai.github.io/swarix/) | Web / PWA | Instant browser playback & PWA |

---

### ✨ What's New in v3.6:
1. 🧑‍🎤 **Real Singer Portraits for All 222+ Singers + Expandable Directory**:
   - Replaced broken Wikimedia links and generic microphone placeholders with live JioSaavn/Deezer CDN portrait resolution (`ArtistAvatarCircle`) + cached disk storage & sleek Obsidian-Gold monogram fallback while loading.
   - Added a 1-tap **`See All 222`** 4-column grid view right in Popular Singers Directory so every Bollywood, Punjabi, Haryanvi, Indie Pop, South Indian & Hip-Hop singer is easy to browse and tap.
2. 🔍 **Popular, New & Trending Same-Name Search Ranking + Selected Song First**:
   - Parsed live JioSaavn `play_count` popularity and `releaseYear` into `SmartSearchEngine` while penalizing unrequested `Lo-Fi`, `Slowed`, `Reverb`, `Remix`, `Karaoke`, and `Instrumental` covers.
   - Clearing stale manual playlist queues when clicking a song from Search ensures your chosen track ALWAYS plays and displays first.
3. 🎵 **Complete Full-Length Songs & Accurate Durations**:
   - Eliminated unbridged 30-second iTunes previews and `_p.mp4` preview clips from search/catalog results and synchronized exact track duration directly from ExoPlayer `STATE_READY`.
4. 🔊 **Strict Volume Stability (Fixed Auto Volume Pumping)**:
   - Added anti-clipping EQ headroom shifting (max band `<= +2 dB`), bit-perfect flat bypass, one-time DSP flat headroom migration for existing installs, and removed mid-track `exoPlayer.replaceMediaItem` reloads.
5. ⚡ **Zero-ANR & Clean Layout**:
   - Fixed Search/Home status bar overlap, hid obstructing Search voice FAB, moved taste-profile & metrics off the Main Thread, and pre-scaled notification thumbnails on `Dispatchers.IO`.
"""
    with open("dist/RELEASE_NOTES.md", "w") as f:
        f.write(notes)
    print("Created dist/RELEASE_NOTES.md successfully.")

if __name__ == "__main__":
    main()
