#!/usr/bin/env python3
import os

def main():
    os.makedirs("dist", exist_ok=True)
    notes = """## 🎵 SOREX / Swarix Music Player v3.13 (Conversational AI Copilot, 4-Mode Recommended/Similar/Familiar Blend, AI DJ Host & Time-Aware Daylist)

Developed & Maintained by **[Ritik Kumar](https://ritikkumarai.vercel.app/)**

---

### 📥 Direct Device Downloads:

| Platform | Download Link | File Type | Description |
| :--- | :--- | :--- | :--- |
| 📱 **Android** | [**swarix.apk**](https://github.com/RitikkumarAI/swarix/releases/download/v3.13/swarix.apk) | `.apk` | Official installable production APK |
| 💻 **Mac (macOS)** | [**swarix.dmg**](https://github.com/RitikkumarAI/swarix/releases/download/v3.13/swarix.dmg) | `.dmg` | Native Apple macOS Disk Image (Swarix.app + Drag-to-Applications) |
| 🖥️ **Windows** | [**swarix.exe**](https://github.com/RitikkumarAI/swarix/releases/download/v3.13/swarix.exe) | `.exe` | Self-extracting Windows installer |
| 🍏 **iOS (iPhone/iPad)** | [**swarix-ios.mobileconfig**](https://github.com/RitikkumarAI/swarix/releases/download/v3.13/swarix-ios.mobileconfig) | `.mobileconfig` | Apple WebClip configuration profile |
| 📦 **Mac Archive** | [**Swarix-for-Mac.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.13/Swarix-for-Mac.zip) | `.zip` | Portable Mac bundle with Swarix.app |
| 📦 **Windows Archive** | [**Swarix-for-Windows.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.13/Swarix-for-Windows.zip) | `.zip` | Portable Windows bundle |
| 🌐 **Web Player (Any OS)** | [**Open Web Player**](https://ritikkumarai.github.io/swarix/) | Web / PWA | Instant browser playback & PWA |

---

### ✨ What's New in v3.13:
1. 🤖 **Swarix AI Copilot Brain (`SwarixAiOrchestrator`) & Real Playlist Saving**:
   - Understands Hindi, Hinglish & English prompts for any singer, mood, language, or lyric snippet, fixes the empty `Save Playlist` bug so every curated track persists to Room DB, and adds follow-up refinement chips (`+ 5 More`, `More Familiar`, `Make Slower`, `Energy Boost`).
2. 🔀 **4-Mode AI Blend System (`Recommended`, `Similar`, `Familiar`, `50/50 Blend`)**:
   - Blend comfort favorites with Two-Tower sonic discoveries cleanly, displaying explicit reason badges under every track.
3. 🌐 **Online Live Search & Lyrics-to-Playlist Resolution**:
   - Automatically searches `JioSaavnService`, `ArtistCatalogRegistry`, and `LRCLIB` when prompted tracks/artists/lyrics are not yet cached locally.
4. 🎙️ **Voice & Chat Action Copilot + Artist/Song Q&A**:
   - Control Equalizer presets, Sleep Timer, Queue Next, Skip to Similar, and ask song/artist questions via text or `VoiceCommandManager`.
5. 🌅 **Time-Aware Daylist & Optional Spotify-Style AI DJ Host**:
   - Dynamic Morning, Afternoon, Evening, and Late Night Daylists on Home & AI + toggleable AI DJ Host (`Off` / `Low Commentary` / `AI DJ Host`) via Settings or AI header.
"""
    with open("dist/RELEASE_NOTES.md", "w", encoding="utf-8") as f:
        f.write(notes)
    print("Created dist/RELEASE_NOTES.md successfully.")

if __name__ == "__main__":
    main()
