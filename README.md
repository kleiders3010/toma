# Toma

A video editor that runs on your own device: no watermark, no account, no paid tier, nothing uploaded.
Android and Windows (Kotlin, Compose).

Being built (2026-11-23). What it does so far:

- A project is a main row of clips played one after another (cut from a video or a still picture, sped up or
  slowed down 0.25x to 4x, its own volume), text on top at set times, and extra sound (music, a voice-over) under
  it, in a 9:16, 16:9, 1:1 or 4:5 frame (`app/shared/src/com/jurisgames/toma/model`).
- The desktop export is one ffmpeg run built from the project (`export/FfmpegExport.kt`).

Tests: `cd app && ./gradlew :desktop:test` (needs ffmpeg and ffprobe on PATH, or `-Pffmpeg=<folder>`): real
exports, read back by ffprobe and compared frame by frame.

License: Apache 2.0.
