#!/usr/bin/env bash
# Package the Windows desktop app: the LGPL ffmpeg build goes into app/desktop/resources/windows (fetch-ffmpeg.sh),
# the font is in resources/common; Compose builds the app with its own runtime, then the MSI. Before the MSI, the
# packaged app runs once with --check (no window): its ffmpeg must run and its font load from where the installer
# puts them.
# Output: app/desktop/build/compose/binaries/main/msi/Toma-<version>.msi
set -euo pipefail
cd "$(dirname "$0")/.."
bash scripts/fetch-ffmpeg.sh
(cd app && ./gradlew -q --no-daemon :desktop:createDistributable)
exe=app/desktop/build/compose/binaries/main/app/Toma/Toma.exe
"$exe" --check || { echo "the packaged app did not find its ffmpeg or font"; exit 1; }
echo "packaged app check: ok"
(cd app && ./gradlew -q --no-daemon :desktop:packageMsi)
ls -la app/desktop/build/compose/binaries/main/msi/
