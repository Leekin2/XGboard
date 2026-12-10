#!/usr/bin/env bash
# Builds XGboard and packs HyperClipFix's engine (engine/clipfix.dex) into the APK as the last
# classesN.dex, so LSPosed loads it together with XGboard's own code. Output: out/XGboard-<ver>.apk
set -euo pipefail
cd "$(dirname "$0")"
./gradlew.bat -q assembleRelease
BT="${ANDROID_HOME:-$LOCALAPPDATA/Android/Sdk}/build-tools/36.0.0"
VER=$(grep -oP "versionName '\K[^']+" app/build.gradle)
mkdir -p out
python -I tools/pack_engine.py app/build/outputs/apk/release/app-release.apk engine/clipfix.dex out/unsigned.apk
"$BT/zipalign.exe" -f -P 16 4 out/unsigned.apk out/aligned.apk
"$BT/apksigner.bat" sign --ks "$USERPROFILE/.android/debug.keystore" --ks-pass pass:android \
    --ks-key-alias androiddebugkey --key-pass pass:android --out "out/XGboard-$VER.apk" out/aligned.apk
rm -f out/unsigned.apk out/aligned.apk out/*.idsig
echo "out/XGboard-$VER.apk"
