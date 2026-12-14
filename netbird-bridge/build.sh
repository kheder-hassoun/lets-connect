#!/usr/bin/env bash
# Builds the NetBird bridge as an Android library and copies it into the app.
# Needs: Go 1.26+, gomobile/gobind on PATH, ANDROID_HOME, NDK 23.1.7779620.
# First run takes several minutes (it compiles NetBird); later runs are cached.
set -euo pipefail
cd "$(dirname "$0")"

: "${ANDROID_HOME:?ANDROID_HOME must point at the Android SDK}"
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/23.1.7779620"
[ -d "$ANDROID_NDK_HOME" ] || { echo "Missing NDK: sdkmanager --install 'ndk;23.1.7779620'"; exit 1; }

# Spike builds arm64 only (every modern phone). Add ,android/arm,android/amd64 for emulators.
TARGETS="${TARGETS:-android/arm64}"

mkdir -p out
# Same linker flags as NetBird's own Android build; max-page-size=16384 = Android 15+ 16 KB pages.
# -s -w strips the symbol table and debug info (about 15 MB smaller); -trimpath drops build paths.
CGO_ENABLED=0 gomobile bind \
  -androidapi 26 \
  -target="$TARGETS" \
  -o out/nbbridge.aar \
  -javapkg=io.nbbridge \
  -trimpath \
  -ldflags="-s -w -linkmode=external -extldflags=-Wl,-z,max-page-size=16384 -checklinkname=0" \
  ./nbbridge

mkdir -p ../app/libs
cp out/nbbridge.aar ../app/libs/nbbridge.aar
ls -lh ../app/libs/nbbridge.aar
