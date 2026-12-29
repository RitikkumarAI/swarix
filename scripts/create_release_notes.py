#!/usr/bin/env python3
import os

def main():
    os.makedirs("dist", exist_ok=True)
    notes = """## 🎵 SOREX / Swarix Music Player v3.15 (Luxury Obsidian-Gold Mac/Windows Desktop App & Signature Mobile Playback UI)

Developed & Maintained by **[Ritik Kumar](https://ritikkumarai.vercel.app/)**

---

### 📥 Direct Device Downloads:

| Platform | Download Link | File Type | Description |
| :--- | :--- | :--- | :--- |
| 📱 **Android** | [**swarix.apk**](https://github.com/RitikkumarAI/swarix/releases/download/v3.15/swarix.apk) | `.apk` | Official installable production APK |
| 💻 **Mac (macOS)** | [**swarix.dmg**](https://github.com/RitikkumarAI/swarix/releases/download/v3.15/swarix.dmg) | `.dmg` | Native macOS Cocoa/WKWebView Desktop App (`Swarix.app`) |
| 🖥️ **Windows** | [**swarix.exe**](https://github.com/RitikkumarAI/swarix/releases/download/v3.15/swarix.exe) | `.exe` | Standalone Windows Desktop Player (`Launch-Swarix.vbs`) |
| 🍏 **iOS (iPhone/iPad)** | [**swarix-ios.mobileconfig**](https://github.com/RitikkumarAI/swarix/releases/download/v3.15/swarix-ios.mobileconfig) | `.mobileconfig` | Apple WebClip configuration profile |
| 📦 **Mac Archive** | [**Swarix-for-Mac.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.15/Swarix-for-Mac.zip) | `.zip` | Portable Mac bundle with `Swarix.app` |
| 📦 **Windows Archive** | [**Swarix-for-Windows.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.15/Swarix-for-Windows.zip) | `.zip` | Portable Windows desktop bundle |
| 🌐 **Web Player (Any OS)** | [**Open Web Player**](https://ritikkumarai.github.io/swarix/) | Web / PWA | Instant 3-column desktop web player & PWA |

---

### ✨ What's New in v3.15:
1. 📱 **Signature Mobile Playback Screen**:
   - Rounded square album cover with champagne-gold border & peeking spinning vinyl, centered symmetrical gold spectrum waveform, glowing gold-ring Play/Pause, `8K ULTRA` / `DSP` / `BASS` badges, and bottom dock (`Queue | EQ | Lyrics | Share | Device`).
   - Inline **`Up Next | Song Radio | More Like This`** queue panel with **`Smart Match`** switch + **`Live Synced Lyrics`** panel with animated gold bars and floating Obsidian-Gold mini player.
2. 💻 **Native macOS Desktop App (`Swarix.app` Universal binary)**:
   - Built with Cocoa + `WKWebView` + embedded `DES` & HTTP Range streaming proxy in `/Applications/Swarix.app` with exact 3-column Obsidian-Gold desktop layout, Swarix AI hero banner, `Your Library`, `Browse by Mood`, `Now Playing` sidebar, `Web Audio` 10-band EQ & synced lyrics.
3. 🪟 **Standalone Windows Desktop Player**:
   - Zero-install Windows `.NET HttpListener` proxy + Microsoft Edge borderless desktop app mode (`Launch-Swarix.vbs`) matching the unified Swarix Desktop UI.
"""
    with open("dist/RELEASE_NOTES.md", "w", encoding="utf-8") as f:
        f.write(notes)
    print("Created dist/RELEASE_NOTES.md successfully.")

if __name__ == "__main__":
    main()
