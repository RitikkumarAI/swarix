#!/usr/bin/env python3
import os

def main():
    os.makedirs("dist", exist_ok=True)
    notes = """## 🎵 SOREX / Swarix Music Player v3.14 (8K Float Studio DSP, Smooth Bluetooth A2DP Audio, Controllable Bass Heavy Tone Studio & Seamless Track Sync)

Developed & Maintained by **[Ritik Kumar](https://ritikkumarai.vercel.app/)**

---

### 📥 Direct Device Downloads:

| Platform | Download Link | File Type | Description |
| :--- | :--- | :--- | :--- |
| 📱 **Android** | [**swarix.apk**](https://github.com/RitikkumarAI/swarix/releases/download/v3.14/swarix.apk) | `.apk` | Official installable production APK |
| 💻 **Mac (macOS)** | [**swarix.dmg**](https://github.com/RitikkumarAI/swarix/releases/download/v3.14/swarix.dmg) | `.dmg` | Native Apple macOS Disk Image (Swarix.app + Drag-to-Applications) |
| 🖥️ **Windows** | [**swarix.exe**](https://github.com/RitikkumarAI/swarix/releases/download/v3.14/swarix.exe) | `.exe` | Self-extracting Windows installer |
| 🍏 **iOS (iPhone/iPad)** | [**swarix-ios.mobileconfig**](https://github.com/RitikkumarAI/swarix/releases/download/v3.14/swarix-ios.mobileconfig) | `.mobileconfig` | Apple WebClip configuration profile |
| 📦 **Mac Archive** | [**Swarix-for-Mac.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.14/Swarix-for-Mac.zip) | `.zip` | Portable Mac bundle with Swarix.app |
| 📦 **Windows Archive** | [**Swarix-for-Windows.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.14/Swarix-for-Windows.zip) | `.zip` | Portable Windows bundle |
| 🌐 **Web Player (Any OS)** | [**Open Web Player**](https://ritikkumarai.github.io/swarix/) | Web / PWA | Instant browser playback & PWA |

---

### ✨ What's New in v3.14:
1. 🎧 **Glitch-Free Bluetooth A2DP & Phone Speaker Audio Engine**:
   - Expanded ExoPlayer jitter buffers (`45s–120s`), bypassed forced Sonic 1.0x pitch resampling and forced binaural spatial downmixing (`SPATIALIZATION_BEHAVIOR_NEVER`), and isolated AI DJ `TextToSpeech` to `USAGE_MEDIA` so Bluetooth speakers never drop to muffled call mode or stutter mid-track.
2. 🎚️ **8K Ultra Floating-Point `DynamicsProcessing` Studio DSP**:
   - Native Android API 28+ 32-bit float 10-band mastering equalizer with automatic anti-clipping pre-gain (`-4.2 dB` headroom protection) and soft-knee `-0.6 dBFS` output limiter, removing legacy HAL clipping and OS DRC pumping.
3. 🔊 **Controllable `Bass Heavy` & Master Tone Studio (`Bass • Vocals • Treble`)**:
   - Independently tune Sub-Bass & Punch, Vocal Clarity (`500Hz–2kHz`), and Treble / 8K Air right inside `Bass Heavy` or any active preset without distortion or losing your preset tuning.
4. 🔀 **Seamless Track Sync (Dual-Deck Overlap)**:
   - Renamed the dual-deck track overlap setting cleanly to **Seamless Track Sync**, preserving smooth 10-second early intro blending without interrupting Bluetooth focus or noisy-output handling.
"""
    with open("dist/RELEASE_NOTES.md", "w", encoding="utf-8") as f:
        f.write(notes)
    print("Created dist/RELEASE_NOTES.md successfully.")

if __name__ == "__main__":
    main()
