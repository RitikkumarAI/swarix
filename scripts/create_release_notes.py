#!/usr/bin/env python3
import os

def main():
    os.makedirs("dist", exist_ok=True)
    notes = """## 🎵 SOREX / Swarix Music Player v3.5 (Liquid-Glass Obsidian Design, Zero-ANR Audio Engine & Stable Streaming)

Developed & Maintained by **[Ritik Kumar](https://ritikkumarai.vercel.app/)**

---

### 📥 Direct Device Downloads:

| Platform | Download Link | File Type | Description |
| :--- | :--- | :--- | :--- |
| 📱 **Android** | [**swarix.apk**](https://github.com/RitikkumarAI/swarix/releases/download/v3.5/swarix.apk) | `.apk` | Official installable production APK |
| 💻 **Mac (macOS)** | [**swarix.dmg**](https://github.com/RitikkumarAI/swarix/releases/download/v3.5/swarix.dmg) | `.dmg` | Native Apple macOS Disk Image (Swarix.app + Drag-to-Applications) |
| 🖥️ **Windows** | [**swarix.exe**](https://github.com/RitikkumarAI/swarix/releases/download/v3.5/swarix.exe) | `.exe` | Self-extracting Windows installer |
| 🍏 **iOS (iPhone/iPad)** | [**swarix-ios.mobileconfig**](https://github.com/RitikkumarAI/swarix/releases/download/v3.5/swarix-ios.mobileconfig) | `.mobileconfig` | Apple WebClip configuration profile |
| 📦 **Mac Archive** | [**Swarix-for-Mac.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.5/Swarix-for-Mac.zip) | `.zip` | Portable Mac bundle with Swarix.app |
| 📦 **Windows Archive** | [**Swarix-for-Windows.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.5/Swarix-for-Windows.zip) | `.zip` | Portable Windows bundle |
| 🌐 **Web Player (Any OS)** | [**Open Web Player**](https://ritikkumarai.github.io/swarix/) | Web / PWA | Instant browser playback & PWA |

---

### ✨ What's New in v3.5:
1. ✨ **Luxury Obsidian & Champagne-Gold Liquid-Glass Design**:
   - Frosted Liquid-Glass Settings cards with specular light rim highlights, ambient obsidian wave glow background, Profile Hero with Golden Crown badge, inline Golden Waveform Equalizer row, inline `[Dark | Light | System]` Theme pill selector, floating Liquid-Glass MiniPlayer (with glowing champagne Play/Pause ring + gold progress), floating Bottom Navigation dome glow, and frosted dark OTA Update modal.
2. ⚡ **Zero-ANR & Smooth 120Hz Navigation**:
   - Offloaded native `Equalizer`, `BassBoost`, `Virtualizer`, `LoudnessEnhancer`, and `Visualizer` Binder/JNI calls onto dedicated single-thread background dispatchers so audio stream transitions never freeze the UI thread.
   - Isolated `friendActivity` (5s tick) and `currentPositionMs` (500ms tick) collectors out of root `SwarixApp`, plus Coil `168x168` thumbnail downsampling on Home.
3. 🔊 **Consistent Volume Stability (Fixed Auto Volume Pumping)**:
   - Balanced EQ headroom & Loudness Normalizer (`+2.5 dB` instead of `+10 dB` hardware DRC pumping), restored `1.0f` player volume reliably on track readiness, fixed premature crossfade fade-out triggers against verified ExoPlayer track duration, and softened transient ducking.
4. 📶 **Weak-Connection Streaming Resilience**:
   - Tuned Media3 ExoPlayer buffers (`1.5s` initial playback, `4.0s` rebuffer cushion, `45s` min buffer) with keep-alive HTTP connections.
5. 🎤 **Includes all v3.4 150+ Singer Discographies, v3.3 Zero-ANR Search & v3.1 Hybrid AI Recommendations**.
"""
    with open("dist/RELEASE_NOTES.md", "w") as f:
        f.write(notes)
    print("Created dist/RELEASE_NOTES.md successfully.")

if __name__ == "__main__":
    main()
