#!/usr/bin/env python3
import os

def main():
    os.makedirs("dist", exist_ok=True)
    notes = """## 🎵 SOREX / Swarix Music Player v3.10 (Full-Length Playback, Instant Speed & Zero ANR/Crashes)

Developed & Maintained by **[Ritik Kumar](https://ritikkumarai.vercel.app/)**

---

### 📥 Direct Device Downloads:

| Platform | Download Link | File Type | Description |
| :--- | :--- | :--- | :--- |
| 📱 **Android** | [**swarix.apk**](https://github.com/RitikkumarAI/swarix/releases/download/v3.10/swarix.apk) | `.apk` | Official installable production APK |
| 💻 **Mac (macOS)** | [**swarix.dmg**](https://github.com/RitikkumarAI/swarix/releases/download/v3.10/swarix.dmg) | `.dmg` | Native Apple macOS Disk Image (Swarix.app + Drag-to-Applications) |
| 🖥️ **Windows** | [**swarix.exe**](https://github.com/RitikkumarAI/swarix/releases/download/v3.10/swarix.exe) | `.exe` | Self-extracting Windows installer |
| 🍏 **iOS (iPhone/iPad)** | [**swarix-ios.mobileconfig**](https://github.com/RitikkumarAI/swarix/releases/download/v3.10/swarix-ios.mobileconfig) | `.mobileconfig` | Apple WebClip configuration profile |
| 📦 **Mac Archive** | [**Swarix-for-Mac.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.10/Swarix-for-Mac.zip) | `.zip` | Portable Mac bundle with Swarix.app |
| 📦 **Windows Archive** | [**Swarix-for-Windows.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.10/Swarix-for-Windows.zip) | `.zip` | Portable Windows bundle |
| 🌐 **Web Player (Any OS)** | [**Open Web Player**](https://ritikkumarai.github.io/swarix/) | Web / PWA | Instant browser playback & PWA |

---

### ✨ What's New in v3.10:
1. 🎵 **Full-Length Playback Reliability (No Mid-Song Cutoff or 30s Previews)**:
   - Purged poisoned partial downloads (`<350 KB`) from local cache and blocked `audio-ssl.itunes.apple.com` / `preview.saavncdn.com` 30-second previews from entering DB, offline cache, or playback queues.
   - Delayed automatic background caching by 8s so ExoPlayer gets uncontested bandwidth at song start; preserved playback position (`savedPos`) across transient network retries and bitrate step-downs; raised crossfade guard to `>45s`.
2. ⚡ **Instant UI Responsiveness & Zero Tab-Switch / Button Hangs**:
   - Kept visited navigation tabs (`Home`, `Search`, `AI`, `Library`, `Settings`) alive in composition while skipping off-screen layout/measure/draw passes, and scoped state collectors to their owning screens instead of the root scaffold.
   - Converted `NowPlayingScreen` to lazy scrolling (`LazyColumn`) without expensive GPU blur and offloaded heavy catalog/recommendation scoring (`NowPlayingScreen`, `SearchScreen`, `LibraryScreen`, `SwarixAiScreen`) onto `Dispatchers.Default`.
3. 🛡️ **Fixed Background AI Crashes & Main-Thread Stalls**:
   - Replaced invalid `gemini-3.8-flash` model IDs across all 8 modules with `gemini-2.0-flash` and stopped unthrottled startup retry storms from `MetadataEnrichmentWorker`.
   - Replaced synchronous `SharedPreferences.apply()` portrait persistence in `JioSaavnService` with debounced `Dispatchers.IO` file writes and moved `Theme.kt` window system-bar updates from `SideEffect` into `LaunchedEffect`.
"""
    with open("dist/RELEASE_NOTES.md", "w") as f:
        f.write(notes)
    print("Created dist/RELEASE_NOTES.md successfully.")

if __name__ == "__main__":
    main()
