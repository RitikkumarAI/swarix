#!/usr/bin/env python3
import os

def main():
    os.makedirs("dist", exist_ok=True)
    notes = """## 🎵 SOREX / Swarix Music Player v3.7 (Zero-ANR Fix, HD Singer Portraits, Exact Track Audio Match & Bit-Clean Volume)

Developed & Maintained by **[Ritik Kumar](https://ritikkumarai.vercel.app/)**

---

### 📥 Direct Device Downloads:

| Platform | Download Link | File Type | Description |
| :--- | :--- | :--- | :--- |
| 📱 **Android** | [**swarix.apk**](https://github.com/RitikkumarAI/swarix/releases/download/v3.7/swarix.apk) | `.apk` | Official installable production APK |
| 💻 **Mac (macOS)** | [**swarix.dmg**](https://github.com/RitikkumarAI/swarix/releases/download/v3.7/swarix.dmg) | `.dmg` | Native Apple macOS Disk Image (Swarix.app + Drag-to-Applications) |
| 🖥️ **Windows** | [**swarix.exe**](https://github.com/RitikkumarAI/swarix/releases/download/v3.7/swarix.exe) | `.exe` | Self-extracting Windows installer |
| 🍏 **iOS (iPhone/iPad)** | [**swarix-ios.mobileconfig**](https://github.com/RitikkumarAI/swarix/releases/download/v3.7/swarix-ios.mobileconfig) | `.mobileconfig` | Apple WebClip configuration profile |
| 📦 **Mac Archive** | [**Swarix-for-Mac.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.7/Swarix-for-Mac.zip) | `.zip` | Portable Mac bundle with Swarix.app |
| 📦 **Windows Archive** | [**Swarix-for-Windows.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.7/Swarix-for-Windows.zip) | `.zip` | Portable Windows bundle |
| 🌐 **Web Player (Any OS)** | [**Open Web Player**](https://ritikkumarai.github.io/swarix/) | Web / PWA | Instant browser playback & PWA |

---

### ✨ What's New in v3.7:
1. 🛡️ **True Zero-ANR ("Swarix isn't responding" Fixed)**:
   - Removed blocking `MusicPlaybackService` startup from `MainActivity.onCreate()`, offloaded `FrameMetrics` logging onto a dedicated background `HandlerThread`, throttled notification updates, prevented `AiMetadataCacheDataStore` from running `seedInitialCacheIfEmpty` repeatedly on `Dispatchers.Main`, and bounded Room metadata enrichment churn.
2. 🎯 **Exact Displayed Song = Exact Playing Audio**:
   - Eliminated blind fallback track masking in `JioSaavnService.resolveSingleItunesTrackToJioSaavn`, forced `exoPlayer.shuffleModeEnabled = false` so `PlayerManager`'s queue index and ExoPlayer timeline never desynchronize, and matched `mediaId` strictly in `onMediaItemTransition`.
3. 🖼️ **Crystal-Clear HD Singer Portraits Everywhere**:
   - Upgraded portrait fetching to `1000x1000` (Deezer XL) and `500x500` (JioSaavn HD) with `512px` Coil rendering across Home **Artist Spotlight**, **Popular Singers Directory**, and **Artist Profile** (eliminating movie poster thumbnails in Artist Spotlight).
4. 🔊 **Bit-Clean Steady Volume (Root-Cause Hardware + AudioFocus Fix)**:
   - Stopped instantiating native `Equalizer`/`BassBoost`/`Virtualizer`/`LoudnessEnhancer` objects on Android's `AudioMixer` when DSP/Normalizer are OFF (so hardware offload plays cleanly without HAL DRC limiter pumping), and moved AudioFocus handling to `AudioFocusManager` so notification pings never trigger 20% volume duck-and-swell waves.
"""
    with open("dist/RELEASE_NOTES.md", "w") as f:
        f.write(notes)
    print("Created dist/RELEASE_NOTES.md successfully.")

if __name__ == "__main__":
    main()
