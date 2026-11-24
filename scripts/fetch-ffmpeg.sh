#!/bin/bash
# Puts the LGPL ffmpeg build the desktop app ships with into app/desktop/resources/windows (not in git: 180 MB).
# LGPL build (no GPL parts such as x264): H.264 comes from the GPU's encoder or Windows' own (Media Foundation),
# OpenH264 last. FFmpeg n8.1.3-39-g660b5aa7db, built by BtbN/FFmpeg-Builds; dated builds expire after ~2 weeks, so
# the first place is our own copy on Toma's GitHub releases, the second BtbN's. Both are checked against SHA256.
set -euo pipefail
cd "$(dirname "$0")/.."
NAME=ffmpeg-n8.1.3-39-g660b5aa7db-win64-lgpl-shared-8.1
SHA=$(cat scripts/ffmpeg.sha256)
OUT=app/desktop/resources/windows
CACHE=${TOMA_CACHE:-/c/AI/Caches/toma-ffmpeg-lgpl}
mkdir -p "$CACHE" "$OUT"
ZIP="$CACHE/$NAME.zip"
ok() { [ -f "$ZIP" ] && echo "$SHA  $ZIP" | sha256sum -c --quiet - 2>/dev/null; }
for url in "https://github.com/kleiders3010/toma/releases/download/ffmpeg-8.1/$NAME.zip" \
           "https://github.com/BtbN/FFmpeg-Builds/releases/download/autobuild-2026-11-23-12-43/$NAME.zip"; do
  ok && break
  curl -sfL --max-time 900 -o "$ZIP.part" "$url" && mv "$ZIP.part" "$ZIP" || rm -f "$ZIP.part"
done
ok || { echo "ffmpeg: no copy with the expected checksum"; exit 1; }
rm -rf "$CACHE/x" && mkdir -p "$CACHE/x" && unzip -q "$ZIP" -d "$CACHE/x"
rm -f "$OUT"/*.exe "$OUT"/*.dll
cp "$CACHE/x/$NAME/bin/"{ffmpeg.exe,ffprobe.exe,*.dll} "$OUT/"
cp "$CACHE/x/$NAME/LICENSE.txt" "$OUT/ffmpeg-license.txt"
cat > "$OUT/ffmpeg-source.txt" <<TXT
Toma uses FFmpeg (https://ffmpeg.org), licensed under the GNU LGPL version 3 (ffmpeg-license.txt), as separate
programs and libraries (ffmpeg.exe, ffprobe.exe, the .dll files) that you may replace with your own build.
This build: $NAME, made by https://github.com/BtbN/FFmpeg-Builds from FFmpeg's source at
https://github.com/FFmpeg/FFmpeg/commit/660b5aa7db . A copy of the exact build is on Toma's GitHub releases.
TXT
echo "ffmpeg ready in $OUT"
