#!/usr/bin/env python3
import os

def main():
    os.makedirs("dist", exist_ok=True)
    notes = """## 🎵 SOREX / Swarix Music Player v3.4 (Complete 150+ Singers Discography, Albums & Playlists)

Developed & Maintained by **[Ritik Kumar](https://ritikkumarai.vercel.app/)**

---

### 📥 Direct Device Downloads:

| Platform | Download Link | File Type | Description |
| :--- | :--- | :--- | :--- |
| 📱 **Android** | [**swarix.apk**](https://github.com/RitikkumarAI/swarix/releases/download/v3.4/swarix.apk) | `.apk` | Official installable production APK |
| 💻 **Mac (macOS)** | [**swarix.dmg**](https://github.com/RitikkumarAI/swarix/releases/download/v3.4/swarix.dmg) | `.dmg` | Native Apple macOS Disk Image (Swarix.app + Drag-to-Applications) |
| 🖥️ **Windows** | [**swarix.exe**](https://github.com/RitikkumarAI/swarix/releases/download/v3.4/swarix.exe) | `.exe` | Self-extracting Windows installer |
| 🍏 **iOS (iPhone/iPad)** | [**swarix-ios.mobileconfig**](https://github.com/RitikkumarAI/swarix/releases/download/v3.4/swarix-ios.mobileconfig) | `.mobileconfig` | Apple WebClip configuration profile |
| 📦 **Mac Archive** | [**Swarix-for-Mac.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.4/Swarix-for-Mac.zip) | `.zip` | Portable Mac bundle with Swarix.app |
| 📦 **Windows Archive** | [**Swarix-for-Windows.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.4/Swarix-for-Windows.zip) | `.zip` | Portable Windows bundle |
| 🌐 **Web Player (Any OS)** | [**Open Web Player**](https://ritikkumarai.github.io/swarix/) | Web / PWA | Instant browser playback & PWA |

---

### ✨ What's New in v3.4:
1. 🎤 **All Songs, Albums & Playlists for 150+ Indian Singers**:
   - Searching any singer by name (e.g. **Atif Aslam**, **Arijit Singh**, **Sonu Nigam**, **KK**, **Diljit Dosanjh**, **Karan Aujla**, **Masoom Sharma**, **Renuka Panwar**, **Sid Sriram**, **Anirudh**, **Divine**, **KR$NA**, **Anuv Jain**, etc.) now loads their full songs, albums, and curated playlists.
   - Multi-source bridge (`JioSaavnService.searchArtistCompleteCatalog`) combines JioSaavn Artist ID pages, official Album details, JioSaavn public playlists, and iTunes IN Discography + automatic full-length 320kbps stream bridging (even for singers delisted from standard JioSaavn keyword index like **Atif Aslam** & **Rahat Fateh Ali Khan**).
2. 📂 **150+ Singer Directory Across 6 Categories in Search**:
   - Browse **Bollywood / Hindi**, **Punjabi**, **Haryanvi**, **Indian Indie Pop**, **South Indian (Tamil, Telugu, Malayalam, Kannada)**, and **Indian Rap / Hip-Hop** directly in Search.
3. 💿 **Upgraded Artist Profile (`Albums`, `Playlists` & `All Songs`)**:
   - Live catalog loading, clickable Album cards, dedicated `Playlists` tab, and complete `All Songs` tracklists with 1-tap `Play`, `Shuffle`, and batch offline download.
4. 🛡️ **Includes all v3.3 Zero-ANR & Error Loop fixes + v3.2 Ultra-Fast UI**.
"""
    with open("dist/RELEASE_NOTES.md", "w") as f:
        f.write(notes)
    print("Created dist/RELEASE_NOTES.md successfully.")

if __name__ == "__main__":
    main()
