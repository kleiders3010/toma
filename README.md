# Toma

A video editor that runs on your own device: no watermark, no account, no paid tier, nothing uploaded.
Android and Windows (Kotlin, Compose).

## What it does

- A row of videos and photos: cut, split at the playhead, reorder, duplicate; speed 0.25x to 4x; volume
- Text on the video: words, size, colour, outline, place and time; long text breaks into lines by itself
- Music and sounds under the video: the part to use, volume, fade in and out; drag them in time
- Frames: 9:16, 16:9, 1:1, 4:5; undo and redo; the project is saved as you work
- Export in 1080p with no watermark and no time limit

## How it is built

- `app/shared`: the project model (`model/`), the editor screen and its state (`ui/`), shared by both apps.
- Desktop (`app/desktop`): preview, playback and export are all one ffmpeg graph built from the project
  (`export/FfmpegExport.kt`), so what plays is what exports. It ships an LGPL ffmpeg build
  (`scripts/fetch-ffmpeg.sh`, not in git) with no GPL parts; H.264 comes from the graphics card's encoder or
  Windows' own, OpenH264 last (`export/Encoders.kt`). Text font: Poppins Bold (SIL OFL).
- Android (`app/android`): Media3. The export is a Transformer Composition (`Media3Project.kt`); the preview is
  CompositionPlayer playing the same Composition, with the text drawn over it from the same picture the export
  lays on (`TextPainter.kt`).

## Tests

- Desktop: `cd app && ./gradlew :desktop:test`: real exports read back by ffprobe and compared frame by frame,
  the editor's actions, the screen drawn off-screen (pictures in `desktop/build/shots`), playback pace, and every
  button fitting a small phone's screen (`PhoneFitTest`, 360 dp).
- Store pictures: `./gradlew :desktop:test --tests '*StoreShots*' -Pstore=1 -Plang=en` (or `es`): phone screenshots
  at 1080x2400; `python store/make_graphics.py [es]`: icon and feature graphic.
- Android: `./gradlew :android:connectedDebugAndroidTest` on a phone or emulator: a real export read back.

## Checking a download

The Windows installer is not code-signed yet, so Windows may say "unknown publisher". Each release's notes list the
SHA-256 of every file; to check yours, in PowerShell: `Get-FileHash .\Toma-<version>.msi` (or `certutil -hashfile
Toma-<version>.msi SHA256`) and compare. The Android app on Google Play is signed by Play.

## Problems or ideas

In the app: Send feedback (top bar). If the app doesn't open at all, open an issue at
https://github.com/kleiders3010/toma/issues or email hello@jurisgames.com.

## License

Apache 2.0. FFmpeg (desktop) is LGPL 3, as separate files you may replace (`ffmpeg-source.txt` next to them says
where its source is). Poppins is SIL Open Font License 1.1.
