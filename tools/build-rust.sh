#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT_DIR="$ROOT_DIR/app/src/main/jniLibs"

# Pick Android NDK from environment or default SDK side-by-side directory
if [[ -z "${ANDROID_NDK_HOME:-}" ]]; then
  if [[ -d "${ANDROID_HOME:-/opt/android-sdk}/ndk" ]]; then
    ANDROID_NDK_HOME="$(ls -d "${ANDROID_HOME:-/opt/android-sdk}/ndk/"* | sort -V | tail -n 1)"
    export ANDROID_NDK_HOME
  else
    echo "ANDROID_NDK_HOME is not set and no NDK was found under ANDROID_HOME." >&2
    exit 1
  fi
fi

echo "Using ANDROID_NDK_HOME=$ANDROID_NDK_HOME"
mkdir -p "$OUT_DIR/arm64-v8a" "$OUT_DIR/armeabi-v7a"

(
  cd "$ROOT_DIR/rust/sora-core"
  cargo ndk \
    --platform 26 \
    -t arm64-v8a \
    -t armeabi-v7a \
    -o "$OUT_DIR" \
    build --release
)

ls -lh "$OUT_DIR/arm64-v8a/libsora_core.so" "$OUT_DIR/armeabi-v7a/libsora_core.so"
