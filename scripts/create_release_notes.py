#!/usr/bin/env python3
import os

def main():
    os.makedirs("dist", exist_ok=True)
    notes = """## 🎵 SOREX / Swarix Music Player v3.1 (Persistent DSP & Audio Quality Lock + Hybrid AI Recommendation Engine)

Developed & Maintained by **[Ritik Kumar](https://ritikkumarai.vercel.app/)**

---

### 📥 Direct Device Downloads:

| Platform | Download Link | File Type | Description |
| :--- | :--- | :--- | :--- |
| 📱 **Android** | [**swarix.apk**](https://github.com/RitikkumarAI/swarix/releases/download/v3.1/swarix.apk) | `.apk` | Official installable production APK |
| 💻 **Mac (macOS)** | [**swarix.dmg**](https://github.com/RitikkumarAI/swarix/releases/download/v3.1/swarix.dmg) | `.dmg` | Native Apple macOS Disk Image (Swarix.app + Drag-to-Applications) |
| 🖥️ **Windows** | [**swarix.exe**](https://github.com/RitikkumarAI/swarix/releases/download/v3.1/swarix.exe) | `.exe` | Self-extracting Windows installer |
| 🍏 **iOS (iPhone/iPad)** | [**swarix-ios.mobileconfig**](https://github.com/RitikkumarAI/swarix/releases/download/v3.1/swarix-ios.mobileconfig) | `.mobileconfig` | Apple WebClip configuration profile |
| 📦 **Mac Archive** | [**Swarix-for-Mac.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.1/Swarix-for-Mac.zip) | `.zip` | Portable Mac bundle with Swarix.app |
| 📦 **Windows Archive** | [**Swarix-for-Windows.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.1/Swarix-for-Windows.zip) | `.zip` | Portable Windows bundle |
| 🌐 **Web Player (Any OS)** | [**Open Web Player**](https://ritikkumarai.github.io/swarix/) | Web / PWA | Instant browser playback & PWA |

---

### ✨ What's New in v3.1:
1. 🎛️ **Persistent DSP, Equalizer & Audio Quality Lock**:
   - Your chosen Equalizer bands, DSP presets (including **Dolby Atmos Spatial** & **Concert Hall Live**), Bass Boost, 3D Virtualizer, DSP toggle, Soundstage Mode, and Audio Streaming Quality stay locked across song transitions and app restarts until you change them yourself.
   - `isAutoGenreEnabled` now defaults to `false` and automatically disables whenever you make manual adjustments so the next song never overrides your tuning.
2. 🧠 **Hybrid AI Music Recommendation Engine**:
   - Combines Content-Based & Cosine Audio Similarity, Implicit Matrix Factorization Collaborative Filtering, Markov Sequential Transitions (`Song A → Song B`), Mood & Language Context, and MMR Diversity with 70%/20%/10% Exploration.
3. 🔁 **Smart Anti-Repetition & Dynamic Queue**:
   - Persistent Last-10/20/50 cooldown windows, artist/album cooldowns, queue deduplication, and manual queue protection completely fix the 4–5 song repetition loop.
4. 📊 **User Taste Profile & Feedback Controls**:
   - Learns from 13 interaction signals (plays, completions, skips, likes, dislikes, replays, playlist actions, shares), includes Dislike ("Not Interested") buttons on recommendations, and adds Personalization & Exploration controls in Settings.
"""
    with open("dist/RELEASE_NOTES.md", "w") as f:
        f.write(notes)
    print("Created dist/RELEASE_NOTES.md successfully.")

if __name__ == "__main__":
    main()
