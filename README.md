# Reeldeck

Download, edit, compress and create media on one Android phone. Everything runs on the phone itself.

**[Download the latest APK](../../releases/latest)** (Android 10 or newer; most phones need the `arm64-v8a` file)

## The sections

- **Download.** Videos and music from YouTube, Instagram, SoundCloud and most other sites, by link or with Share. Quality, formats, playlists, subtitles, cover art, parallel downloads, website logins.
- **Edit.** A video editor with several tracks, a photo editor with layers, a sound editor, GIFs, a converter, and **Compress**, which makes finished videos smaller and says beforehand how small and what that does to the picture.
- **Visuals.** Turns a track into a music video that moves with it: sixty scenes that follow the kick, the bass and the drops.
- **Stickers.** Sticker packs for WhatsApp from photos, videos, GIFs or words, moving and with sound.
- **Library.** Everything the app has saved, what is being made right now, and what was interrupted.

Files move between the sections: a download can be edited, made smaller, turned into a sticker or a music video from its menu, and so can everything in the library and every file shared from another app.

Tablets and foldables get their own layout: sections along the left edge, and an editor whose options stay open next to the picture.

Long jobs go on with the app closed. If the app is killed in the middle, it takes the video up again from the last finished part.

## How it is built

| Part | Where |
| --- | --- |
| Screens, downloads, editors, stickers (Java) | `app/src/main/java/io/github/andreiculeva/reeldeck/` |
| Library, compression, visuals and sharing (Kotlin) | `Shell.kt`, `LibraryHome.kt`, `Compress.kt`, `VisualsHome.kt`, `VisualActivity.kt`, `Go.kt`, `OpenActivity.kt` in the same place |
| Beat analysis, scenes, video engine | `visual/engine`, `visual/gl`, `visual/media`, with the shaders in `assets/visual` |
| Italian texts | `assets/it.json` and `res/values-it` |

`Go.kt` holds every way from one section to another. `visual/media/Shelf.kt` and `Exports.kt` keep the waiting line of long jobs, `Film.kt` writes an MP4 that can be continued after a crash.

`./gradlew assembleDebug` needs JDK 17 or newer and the Android SDK.

## Tests

Each push to `main` or `dev` builds the app and uses it on emulated phones with Android 10 to 16: downloads, all editors, stickers, compression and visuals with crashes and pauses in the middle, files going from section to section, every screen on a tablet, a foldable and a phone on its side, and thousands of random taps. The exported files are measured. Pictures of the last run are on the `results-…` branches. `[test: together, studio]` in a commit message runs only those, `[test: none]` only builds.

The signing key is in a draft release that only people with write access can see. Do not publish or delete it.

## Licenses

The app contains [youtubedl-android](https://github.com/yausername/youtubedl-android) and FFmpeg, which are under the GNU GPL 3.0, so the app as a whole is distributed under those terms. Also: yt-dlp (Unlicense), Python (PSF), Lucide icons (ISC), Instrument Sans, Archivo and other fonts (SIL OFL), skull model from [Babylon.js Assets](https://github.com/BabylonJS/Assets) and bone photograph by [J. Yamashita, AIST](https://github.com/yamashita-juli/Dry-skulls-CT-and-STL) (both CC BY 4.0). The full list is in the app under Options, Updates and about.
