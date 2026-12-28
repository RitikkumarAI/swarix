#!/usr/bin/env python3
import os

def main():
    os.makedirs("dist", exist_ok=True)
    notes = """## 🎵 SOREX / Swarix Music Player v3.11 (Uncut Full Songs, Zero Call/Alarm Auto-Resume & Spotify Two-Tower + BaRT AI)

Developed & Maintained by **[Ritik Kumar](https://ritikkumarai.vercel.app/)**

---

### 📥 Direct Device Downloads:

| Platform | Download Link | File Type | Description |
| :--- | :--- | :--- | :--- |
| 📱 **Android** | [**swarix.apk**](https://github.com/RitikkumarAI/swarix/releases/download/v3.11/swarix.apk) | `.apk` | Official installable production APK |
| 💻 **Mac (macOS)** | [**swarix.dmg**](https://github.com/RitikkumarAI/swarix/releases/download/v3.11/swarix.dmg) | `.dmg` | Native Apple macOS Disk Image (Swarix.app + Drag-to-Applications) |
| 🖥️ **Windows** | [**swarix.exe**](https://github.com/RitikkumarAI/swarix/releases/download/v3.11/swarix.exe) | `.exe` | Self-extracting Windows installer |
| 🍏 **iOS (iPhone/iPad)** | [**swarix-ios.mobileconfig**](https://github.com/RitikkumarAI/swarix/releases/download/v3.11/swarix-ios.mobileconfig) | `.mobileconfig` | Apple WebClip configuration profile |
| 📦 **Mac Archive** | [**Swarix-for-Mac.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.11/Swarix-for-Mac.zip) | `.zip` | Portable Mac bundle with Swarix.app |
| 📦 **Windows Archive** | [**Swarix-for-Windows.zip**](https://github.com/RitikkumarAI/swarix/releases/download/v3.11/Swarix-for-Windows.zip) | `.zip` | Portable Windows bundle |
| 🌐 **Web Player (Any OS)** | [**Open Web Player**](https://ritikkumarai.github.io/swarix/) | Web / PWA | Instant browser playback & PWA |

---

### ✨ What's New in v3.11:
1. 🎵 **100% Uncut Full-Length Songs (Intro to Outro Intact)**:
   - Switched default Crossfade to **Off (0ms pure gapless)** with an automatic one-time migration so songs no longer start muted or fade out 5 seconds early.
   - Added duration-verified audio cache integrity (`>= 900KB` and matching track duration floor) so half-downloaded `.m4a`/`.mp3` files are purged automatically, blocked `<60s` / `media_preview_url` clips, enabled ExoPlayer CBR seeking, and filtered local `<45s` clips/ringtones.
2. 📞 **Fixed Auto-Playing Music After Phone Calls & Alarms**:
   - Upgraded `AudioFocusManager` + `MusicPlaybackService` `ForwardingPlayer` so paused players explicitly abandon audio focus (`onUserPaused`) and never trigger auto-resume on `AUDIOFOCUS_GAIN` after calls end or alarms stop.
3. 🧠 **Spotify-Architecture Multi-Stage AI Recommendations (`SpotifyTwoTowerModel` + `SpotifyBaRTBanditService`)**:
   - **Stage 1 Two-Tower Retrieval:** 16-dimensional L2-normalized Item & Dual-Horizon User Embeddings (long-term taste + short-term session trajectory).
   - **Stage 2 Contextual Co-Listening:** Expanded Peer-Artist Co-Listening Graph (`CandidateGenerationService` + `CollaborativeFilteringService`).
   - **Stage 3 Spotify BaRT Bandit:** Beta-Bernoulli / UCB1 Multi-Armed Bandit trained online via Spotify's `>=30s` listen vs `<30s` skip rule.
   - **Stage 4 Multi-Objective Ranking & Re-Ranking:** Blends `P(SAT)`, `P(Discovery)`, and `P(ContextualFlow)` with MMR artist/album diversity.
"""
    with open("dist/RELEASE_NOTES.md", "w") as f:
        f.write(notes)
    print("Created dist/RELEASE_NOTES.md successfully.")

if __name__ == "__main__":
    main()
