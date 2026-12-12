#!/usr/bin/env python3
import os

def main():
    os.makedirs("dist", exist_ok=True)
    notes = """## 🎵 SOREX / Swarix Music Player v3.3 (Zero-ANR Stability Fix & Full Multi-Mirror Bollywood Search)

Developed & Maintained by **[Ritik Kumar](https://ritikkumarai.vercel.app/)**

---

### 📥 Direct Device Downloads:

| Platform | Download Link | File Type | Description |
| :--- | :--- | :--- | :--- |
| 📱 **Android** | [**swarix.apk**](https://github.com/RitikkumarAI/swarix/releases/download/v3.3/swarix.apk) | `.apk` | Official installable production APK |
| 💻 **Mac (macOS)** | [**swarix.dmg**](https://github.com/RitikkumarAI/swarix/releases/download/v3.3/swarix.dmg) | `.dmg` | Native Apple macOS Disk Image (Swarix.app + Drag-to-Applications) |
| 🖥️ **Windows** | [**swarix.exe**](https://github.com/RitikkumarAI/swarix/releases/download/v3.3/swarix.exe) | `.exe` | Self-extracting Windows installer |
| 🍏 **iOS (iPhone/iPad)** | [**swarix-ios.mobileconfig**](https://github.com/RitikkumarAI/swarix/releases/download/v3.3/swarix-ios.mobileconfig) | `.mobileconfig` | Apple WebClip configuration profile |
| 📦 **Mac Archive** | [**Swarix-for-Mac.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.3/Swarix-for-Mac.zip) | `.zip` | Portable Mac bundle with Swarix.app |
| 📦 **Windows Archive** | [**Swarix-for-Windows.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.3/Swarix-for-Windows.zip) | `.zip` | Portable Windows bundle |
| 🌐 **Web Player (Any OS)** | [**Open Web Player**](https://ritikkumarai.github.io/swarix/) | Web / PWA | Instant browser playback & PWA |

---

### ✨ What's New in v3.3:
1. 🛡️ **Zero-ANR Stability & Repeated-Error Fix**:
   - Broke the infinite `PlayerManager` + `PlaybackHealthManager` recovery/retry loop with bounded error caps and cooldowns so failed streams never trigger "App is not responding" or cascading error storms.
   - Eliminated synchronous Main-thread disk `stat()` calls in `LocalStorageCacheManager`, moved `DailyMix` generation, `WorkManager` scheduling, and artwork pixel extraction off the Main thread, and removed per-row spring animation coroutines.
2. 🔍 **Complete Multi-Mirror Bollywood & All-Song Search**:
   - Upgraded `JioSaavnService` to query primary JioSaavn pages 1–2, mirror API (`jiosaavn-api-privatecvc2`), and Bollywood movie/album tracks in parallel, with clean JSON sanitization and media preview fallbacks.
   - Removed the 30-item cap and strict score-drop in `SearchScreen` / `SmartSearchEngine` so all returned Bollywood & online tracks remain visible, while offloading filtering, fuzzy matching, and discography extraction to `Dispatchers.Default`.
3. ⚡ **Includes all v3.2 & v3.1 Upgrades**:
   - Ultra-fast UI with isolated progress/timer recompositions, shared Coil RAM/disk cache, Hybrid AI Recommendation Engine, and Persistent DSP/EQ Lock.
"""
    with open("dist/RELEASE_NOTES.md", "w") as f:
        f.write(notes)
    print("Created dist/RELEASE_NOTES.md successfully.")

if __name__ == "__main__":
    main()
