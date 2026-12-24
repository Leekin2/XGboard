#!/usr/bin/env bash
# Builds XGboard and packs the embedded engine DEX files into the APK as extra
# classesN.dex so LSPosed loads them together with XGboard. Output: out/XGboard-<ver>.apk
set -euo pipefail
cd "$(dirname "$0")"
./gradlew.bat -q assembleRelease
SDK="${ANDROID_HOME:-${LOCALAPPDATA:-}/Android/Sdk}"
BT_VER=$(grep -m 1 -oP "buildToolsVersion\s*=?\s*['\"]\K[^'\"]+" app/build.gradle || true)
BT_VER="${BT_VER:-36.0.0}"
BT="$SDK/build-tools/$BT_VER"
VER=$(grep -m 1 -oP "versionName\s*=?\s*['\"]\K[^'\"]+" app/build.gradle)
KS="${XGBOARD_KEYSTORE:-${USERPROFILE:-$HOME}/.android/debug.keystore}"
KS_PASS="${XGBOARD_KS_PASS:-pass:android}"
KEY_ALIAS="${XGBOARD_KEY_ALIAS:-androiddebugkey}"
KEY_PASS="${XGBOARD_KEY_PASS:-pass:android}"
mkdir -p out
python -I tools/pack_engine.py app/build/outputs/apk/release/app-release.apk engine/clipfix.dex out/unsigned.apk
"$BT/zipalign.exe" -f -P 16 4 out/unsigned.apk out/aligned.apk
"$BT/apksigner.bat" sign --ks "$KS" --ks-pass "$KS_PASS" \
    --ks-key-alias "$KEY_ALIAS" --key-pass "$KEY_PASS" --out "out/XGboard-$VER.apk" out/aligned.apk
rm -f out/unsigned.apk out/aligned.apk out/*.idsig
echo "out/XGboard-$VER.apk"
