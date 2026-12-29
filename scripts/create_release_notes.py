#!/usr/bin/env python3
import os

def main():
    os.makedirs("dist", exist_ok=True)
    notes = """## 🎵 SOREX / Swarix Music Player v3.17 (Desktop Settings, Instant Live Auto-Updates, Devanagari Lyric Search & Complete Horror/Punjabi/Romantic Catalog)

Developed & Maintained by **[Ritik Kumar](https://ritikkumarai.vercel.app/)**

---

### 📥 Direct Device Downloads:

| Platform | Download Link | File Type | Description |
| :--- | :--- | :--- | :--- |
| 📱 **Android** | [**swarix.apk**](https://github.com/RitikkumarAI/swarix/releases/download/v3.17/swarix.apk) | `.apk` | Official installable production APK |
| 💻 **Mac (macOS)** | [**swarix.dmg**](https://github.com/RitikkumarAI/swarix/releases/download/v3.17/swarix.dmg) | `.dmg` | Native macOS Cocoa/WKWebView Desktop App (`Swarix.app`) |
| 🖥️ **Windows** | [**swarix.exe**](https://github.com/RitikkumarAI/swarix/releases/download/v3.17/swarix.exe) | `.exe` | Standalone Windows Desktop Player (`Launch-Swarix.vbs`) |
| 🍏 **iOS (iPhone/iPad)** | [**swarix-ios.mobileconfig**](https://github.com/RitikkumarAI/swarix/releases/download/v3.17/swarix-ios.mobileconfig) | `.mobileconfig` | Apple WebClip configuration profile |
| 📦 **Mac Archive** | [**Swarix-for-Mac.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.17/Swarix-for-Mac.zip) | `.zip` | Portable Mac bundle with `Swarix.app` |
| 📦 **Windows Archive** | [**Swarix-for-Windows.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.17/Swarix-for-Windows.zip) | `.zip` | Portable Windows desktop bundle |
| 🌐 **Web Player (Any OS)** | [**Open Web Player**](https://ritikkumarai.github.io/swarix/) | Web / PWA | Instant 3-column desktop web player & PWA |

---

### ✨ What's New in v3.17:
1. ⚙️ **MacBook / Desktop Settings & Instant On-Screen Live Auto-Updates**:
   - Added complete Settings page to `Swarix.app` & Windows/Web Desktop mirroring Mobile (8K DSP, Bass Heavy, Seamless Track Sync toggle + overlap duration slider, 320/160/96 kbps Streaming Bitrate, Auto-Update banner toggle, current version display, multi-OS download cards, and one-click Mac self-updater). Both Mac & Android now display an instant live update banner on screen on release/resume.
2. 🔎 **Devanagari Lyrics, Actor/Composer Search & Full SoundCloud HLS Playback**:
   - Added Hindi Devanagari-to-Roman phonetic transliteration and SoundCloud AAC `.m3u8` streaming (Media3 `exoplayer-hls` on Android + native/`hls.js` on Desktop) so searches like `'तेरी यादों से दूरी बेहतर है'` (*Teri Yaadon Se - Blood Money*) and `'जो तेरे संग काटे रातें'` (*Jo Tere Sang - Blood Money*) resolve & play full-length songs cleanly.
3. 🎬 **Clickable Movie/Album Cards + Horror, Romantic & Punjabi Expansion**:
   - Searching by movie name (`Blood Money`, `1920`, `Raaz`, `1920 Evil Returns`, `Awarapan`, `Murder 3`) or horror/romantic/Punjabi keywords surfaces clickable **Movies & Albums** cards opening every soundtrack song, plus expanded coverage for `Mustafa Zahid`, `Pranay M. Rijia`, `Kunal Khemu`, `Amrita Puri`, `Arjan Dhillon`, `Babbu Maan`, `Amar Singh Chamkila`, and `Hustinder`.
"""
    with open("dist/RELEASE_NOTES.md", "w", encoding="utf-8") as f:
        f.write(notes)
    print("Created dist/RELEASE_NOTES.md successfully.")

if __name__ == "__main__":
    main()
