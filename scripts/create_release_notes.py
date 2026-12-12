#!/usr/bin/env python3
import os

def main():
    os.makedirs("dist", exist_ok=True)
    notes = """## 🎵 SOREX / Swarix Music Player v3.2 (Ultra-Fast UI Engine, Zero-Lag Tab Switching & Instant Playback Controls)

Developed & Maintained by **[Ritik Kumar](https://ritikkumarai.vercel.app/)**

---

### 📥 Direct Device Downloads:

| Platform | Download Link | File Type | Description |
| :--- | :--- | :--- | :--- |
| 📱 **Android** | [**swarix.apk**](https://github.com/RitikkumarAI/swarix/releases/download/v3.2/swarix.apk) | `.apk` | Official installable production APK |
| 💻 **Mac (macOS)** | [**swarix.dmg**](https://github.com/RitikkumarAI/swarix/releases/download/v3.2/swarix.dmg) | `.dmg` | Native Apple macOS Disk Image (Swarix.app + Drag-to-Applications) |
| 🖥️ **Windows** | [**swarix.exe**](https://github.com/RitikkumarAI/swarix/releases/download/v3.2/swarix.exe) | `.exe` | Self-extracting Windows installer |
| 🍏 **iOS (iPhone/iPad)** | [**swarix-ios.mobileconfig**](https://github.com/RitikkumarAI/swarix/releases/download/v3.2/swarix-ios.mobileconfig) | `.mobileconfig` | Apple WebClip configuration profile |
| 📦 **Mac Archive** | [**Swarix-for-Mac.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.2/Swarix-for-Mac.zip) | `.zip` | Portable Mac bundle with Swarix.app |
| 📦 **Windows Archive** | [**Swarix-for-Windows.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.2/Swarix-for-Windows.zip) | `.zip` | Portable Windows bundle |
| 🌐 **Web Player (Any OS)** | [**Open Web Player**](https://ritikkumarai.github.io/swarix/) | Web / PWA | Instant browser playback & PWA |

---

### ✨ What's New in v3.2:
1. ⚡ **Ultra-Fast UI & Zero-Lag Navigation**:
   - Eliminated 500ms root recomposition storms from playback position ticks across `HomeScreen`, `SearchScreen`, `LibraryScreen`, and `SettingsScreen`.
   - Added `SaveableStateHolder` tab state retention and offloaded `SearchScreen` ranking & recommendations onto `Dispatchers.Default`.
2. 🎯 **Instant Button Response & Crisp Transitions**:
   - Replaced sluggish low-stiffness springs and zero-indication taps with 55ms scale response + immediate Material ripple feedback and halved screen transition durations.
   - `playSong` now triggers ExoPlayer playback immediately with zero synchronous Main-thread recommendation scoring blocking tap feedback.
3. 🖼️ **Shared Coil RAM/Disk Caching & Stable List Keys**:
   - Implemented `ImageLoaderFactory` (25% RAM + 150MB disk cache, hardware bitmaps, 144px row thumbnail downsampling) and added stable keys to `LazyColumn`/`LazyRow` items across screens.
4. 🧠 **Includes all v3.1 Capabilities**:
   - Persistent DSP/Equalizer (Dolby Atmos & Concert Hall) & Audio Quality Lock + Hybrid AI Music Recommendation Engine.
"""
    with open("dist/RELEASE_NOTES.md", "w") as f:
        f.write(notes)
    print("Created dist/RELEASE_NOTES.md successfully.")

if __name__ == "__main__":
    main()
