#!/usr/bin/env python3
import os

def main():
    os.makedirs("dist", exist_ok=True)
    notes = """## 🎵 SOREX / Swarix Music Player v3.9 (Zero ANR Playback, 2GB Cache, Global + India Charts & Smarter AI Mixes)

Developed & Maintained by **[Ritik Kumar](https://ritikkumarai.vercel.app/)**

---

### 📥 Direct Device Downloads:

| Platform | Download Link | File Type | Description |
| :--- | :--- | :--- | :--- |
| 📱 **Android** | [**swarix.apk**](https://github.com/RitikkumarAI/swarix/releases/download/v3.9/swarix.apk) | `.apk` | Official installable production APK |
| 💻 **Mac (macOS)** | [**swarix.dmg**](https://github.com/RitikkumarAI/swarix/releases/download/v3.9/swarix.dmg) | `.dmg` | Native Apple macOS Disk Image (Swarix.app + Drag-to-Applications) |
| 🖥️ **Windows** | [**swarix.exe**](https://github.com/RitikkumarAI/swarix/releases/download/v3.9/swarix.exe) | `.exe` | Self-extracting Windows installer |
| 🍏 **iOS (iPhone/iPad)** | [**swarix-ios.mobileconfig**](https://github.com/RitikkumarAI/swarix/releases/download/v3.9/swarix-ios.mobileconfig) | `.mobileconfig` | Apple WebClip configuration profile |
| 📦 **Mac Archive** | [**Swarix-for-Mac.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.9/Swarix-for-Mac.zip) | `.zip` | Portable Mac bundle with Swarix.app |
| 📦 **Windows Archive** | [**Swarix-for-Windows.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.9/Swarix-for-Windows.zip) | `.zip` | Portable Windows bundle |
| 🌐 **Web Player (Any OS)** | [**Open Web Player**](https://ritikkumarai.github.io/swarix/) | Web / PWA | Instant browser playback & PWA |

---

### ✨ What's New in v3.9:
1. 🛡️ **Eliminated "Swarix isn't responding" (ANR) Warnings & Freezes**:
   - Deferred `NowPlayingScreen` vinyl disc rotation (`graphicsLayer`), `DynamicBackgroundEngine`, and `VisualWaveformComponent` animations strictly to GPU draw phases instead of 120Hz full-screen Compose recompositions.
   - Resolved `MediaSessionService` foreground service lifecycle & notification ID 1001 conflicts with coalesced updates, reused `PendingIntent`s, and unconditional foreground promotion on `onStartCommand`.
2. 🎵 **Zero Playback Error Loops & Queue Preservation**:
   - Fixed `PlayerManager.onMediaItemTransition` resetting `consecutiveErrorCount`, added queue-preserving `replaceMediaItem` bitrate step-down (`320 -> 160 -> 96kbps`), added automatic stream re-resolution via `JioSaavnService.resolvePlayableSong`, and fixed `STATE_IDLE` recovery after skips.
3. 💾 **Larger Heap, 2GB Cache, Room WAL & Faster Scans**:
   - Enabled `android:largeHeap="true"` and `android:hardwareAccelerated="true"`, upgraded offline LRU cache from 500MB to **2 GB**, enabled SQLite `WRITE_AHEAD_LOGGING`, and downsampled embedded local album art decoding (`<= 512px`, `RGB_565`).
4. 🌍 **Expanded India + Global Catalog (JioSaavn + Apple Music Top Charts + Audius) & Hybrid AI Engine**:
   - Replaced dead Vercel mirror with native `artist.getArtistPageDetails`, `content.getCharts`, `webapi.getLaunchData`, Apple Music Top 25 India & US RSS charts, multi-region iTunes (`IN` + `US`), and Audius full-track streaming.
   - Added 30+ Global/Pop stars (`ArtistRegionCategory.GLOBAL`), wired Search Trending Chart cards & Library Artist/Album click navigation, healed duplicate seed streams, and integrated upgraded multi-signal recommendation ranking & anti-repetition.
"""
    with open("dist/RELEASE_NOTES.md", "w") as f:
        f.write(notes)
    print("Created dist/RELEASE_NOTES.md successfully.")

if __name__ == "__main__":
    main()
