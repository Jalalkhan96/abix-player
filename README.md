# ABIX Player

A lightweight Android audio player by **ABIX Lab** — no ads, no tracking, everything stays on your device.

**Current version: v4.3**

## Features

- Browse and play your local music library and folders
- Background playback with a foreground player service and media notification
- Floating overlay mini-player (picture-in-picture style) so you can keep listening while using other apps
- Repeat (all / one), shuffle, favourites, search and playlists
- Sleep timer
- Day / night friendly UI that follows your system theme
- Album-art display with a clean placeholder when no art is available
- Independent queues for both decks, asynchronous playback recovery and a glass-inspired interface

## Download

Grab the latest APK from the [Releases](https://github.com/Jalalkhan96/abix-player/releases) page and install it on your phone (you may need to allow "install from unknown sources" once).

## Build from source

The app is plain Android framework Java — no Gradle, no AndroidX. The build script uses the standard SDK command-line tools:

```bash
# needs: JDK 17, Android SDK platform 35 + build-tools 35.0.0
./build.sh
```

`build.sh` runs the full manual pipeline: `aapt2 → javac → d8 → zipalign → apksigner`.
You will need your own signing keystore — the release keystore is **not** included in this repo.

## Layout

- `src/com/abixlab/audioplayer/MainActivity.java` — the whole UI (programmatic, no layout XML)
- `src/com/abixlab/audioplayer/PlayerService.java` — background playback service
- `src/com/abixlab/audioplayer/OverlayService.java` — floating mini-player
- `res/drawable/` — vector icons

## License

MIT — see [LICENSE](LICENSE).

Made by [Jalal Khan](https://github.com/Jalalkhan96) · ABIX Lab. If you find it useful, a ⭐ is appreciated — let's collab!
