#!/usr/bin/env python3
import os

def main():
    os.makedirs("dist", exist_ok=True)
    notes = """## 🎵 SOREX / Swarix Music Player v3.16 (Smooth Mac Desktop App, Complete Bollywood Catalog, Authentic OST Covers & Verified Singer Portraits)

Developed & Maintained by **[Ritik Kumar](https://ritikkumarai.vercel.app/)**

---

### 📥 Direct Device Downloads:

| Platform | Download Link | File Type | Description |
| :--- | :--- | :--- | :--- |
| 📱 **Android** | [**swarix.apk**](https://github.com/RitikkumarAI/swarix/releases/download/v3.16/swarix.apk) | `.apk` | Official installable production APK |
| 💻 **Mac (macOS)** | [**swarix.dmg**](https://github.com/RitikkumarAI/swarix/releases/download/v3.16/swarix.dmg) | `.dmg` | Native macOS Cocoa/WKWebView Desktop App (`Swarix.app`) |
| 🖥️ **Windows** | [**swarix.exe**](https://github.com/RitikkumarAI/swarix/releases/download/v3.16/swarix.exe) | `.exe` | Standalone Windows Desktop Player (`Launch-Swarix.vbs`) |
| 🍏 **iOS (iPhone/iPad)** | [**swarix-ios.mobileconfig**](https://github.com/RitikkumarAI/swarix/releases/download/v3.16/swarix-ios.mobileconfig) | `.mobileconfig` | Apple WebClip configuration profile |
| 📦 **Mac Archive** | [**Swarix-for-Mac.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.16/Swarix-for-Mac.zip) | `.zip` | Portable Mac bundle with `Swarix.app` |
| 📦 **Windows Archive** | [**Swarix-for-Windows.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.16/Swarix-for-Windows.zip) | `.zip` | Portable Windows desktop bundle |
| 🌐 **Web Player (Any OS)** | [**Open Web Player**](https://ritikkumarai.github.io/swarix/) | Web / PWA | Instant 3-column desktop web player & PWA |

---

### ✨ What's New in v3.16:
1. 💻 **Smooth macOS Desktop App & Zero-Error Streaming**:
   - Upgraded `SwarixMacMain.swift` with real-time `URLSessionDataDelegate` socket relay & HTTP Range streaming, `SIGPIPE` safety, automatic `_320` -> `_160` -> `_96` bitrate step-down fallback, dead mirror removal, and fixed window background drag so seek/volume/EQ sliders track smoothly.
2. 🎤 **Complete Bollywood Singers & Movie Soundtrack Catalog**:
   - Expanded Bollywood playback & composer roster (Abhijeet, Hariharan, S.P. Balasubrahmanyam, Lucky Ali, A.R. Rahman, Sachet-Parampara, Jasleen Royal, Shankar-Ehsaan-Loy, Kavita Seth, etc.) across Android Search & Desktop `Popular Singers` / `Verified Singer` spotlight cards.
3. 🖼️ **Authentic Album Covers & High-Res Singer Face Portraits**:
   - Added compilation-spam filtering (`Best Of`, `Collection`, `World Music Day`, etc.) so songs display official film soundtrack / single covers, and enforced genuine singer face portraits (`/artists/_500x500` & exact-name Deezer `1000x1000`) instead of mismatched posters.
"""
    with open("dist/RELEASE_NOTES.md", "w", encoding="utf-8") as f:
        f.write(notes)
    print("Created dist/RELEASE_NOTES.md successfully.")

if __name__ == "__main__":
    main()
