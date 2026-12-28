#!/usr/bin/env python3
import os

def main():
    os.makedirs("dist", exist_ok=True)
    notes = """## 🎵 SOREX / Swarix Music Player v3.12 (Apple Music Dual-Deck AutoMix, Elastic + Vector + Lyrics Search & Complete Haryanvi/Bollywood Catalog)

Developed & Maintained by **[Ritik Kumar](https://ritikkumarai.vercel.app/)**

---

### 📥 Direct Device Downloads:

| Platform | Download Link | File Type | Description |
| :--- | :--- | :--- | :--- |
| 📱 **Android** | [**swarix.apk**](https://github.com/RitikkumarAI/swarix/releases/download/v3.12/swarix.apk) | `.apk` | Official installable production APK |
| 💻 **Mac (macOS)** | [**swarix.dmg**](https://github.com/RitikkumarAI/swarix/releases/download/v3.12/swarix.dmg) | `.dmg` | Native Apple macOS Disk Image (Swarix.app + Drag-to-Applications) |
| 🖥️ **Windows** | [**swarix.exe**](https://github.com/RitikkumarAI/swarix/releases/download/v3.12/swarix.exe) | `.exe` | Self-extracting Windows installer |
| 🍏 **iOS (iPhone/iPad)** | [**swarix-ios.mobileconfig**](https://github.com/RitikkumarAI/swarix/releases/download/v3.12/swarix-ios.mobileconfig) | `.mobileconfig` | Apple WebClip configuration profile |
| 📦 **Mac Archive** | [**Swarix-for-Mac.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.12/Swarix-for-Mac.zip) | `.zip` | Portable Mac bundle with Swarix.app |
| 📦 **Windows Archive** | [**Swarix-for-Windows.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.12/Swarix-for-Windows.zip) | `.zip` | Portable Windows bundle |
| 🌐 **Web Player (Any OS)** | [**Open Web Player**](https://ritikkumarai.github.io/swarix/) | Web / PWA | Instant browser playback & PWA |

---

### ✨ What's New in v3.12:
1. 🎚️ **Apple Music Style Dual-Deck AutoMix Overlap (Toggleable ON/OFF in Settings)**:
   - Genuine second `ExoPlayer` standby deck pre-buffers the next track and mixes it simultaneously during the final 10 seconds (e.g., bringing Track 2 in smoothly at `2:50` on a `3:00` song) via an equal-power cosine transition curve.
   - Instant ON/OFF toggle + customizable mix-in overlap timing (`5s`–`15s`) inside **Settings → Apple Music AutoMix Overlap** and **Crossfade Settings**.
2. 🔍 **Elasticsearch + Hybrid Vector + Typo-Tolerant Search + Related Songs**:
   - Multi-field BM25 relevance scoring (`title`, `artist`, `album`, `lyrics`), Damerau-Levenshtein & phonetic transliteration typo tolerance, and clickable **Did you mean** query correction.
   - Character tri-gram sparse cosine + 16-d `SpotifyTwoTowerModel` vector retrieval surfaces **Related & Vector Similar Songs** right under your search hits.
3. 📝 **Full Lyrics Search Worldwide (`LyricsSearch` + Live LRCLIB Bridge)**:
   - Type any lyric line in search to match local indexed lyrics or live synchronized lyrics worldwide (`lrclib.net` -> 320kbps full JioSaavn/Audius playback).
4. 🌟 **Expanded Bollywood & Haryanvi Catalog + Upgraded Spotify AI UX**:
   - Expanded Bollywood & Haryanvi artist directory with fuzzy spelling resolution (`Masoom Sharma`, `Dhanda Nyoliwala`, `Gulzaar Chhaniwala`, `Pranjal Dahiya`, `Kishore Kumar`, etc.) + regional chart hydration.
   - Added **Discover Weekly** Two-Tower exploration mix, **Because You Played** Home recommendations & live % sonic match badges.
"""
    with open("dist/RELEASE_NOTES.md", "w", encoding="utf-8") as f:
        f.write(notes)
    print("Created dist/RELEASE_NOTES.md successfully.")

if __name__ == "__main__":
    main()
