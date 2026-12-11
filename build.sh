#!/usr/bin/env bash
# Local build (Linux/macOS). Requirements: JDK 17, Android SDK (platform 34, build-tools 34),
# Android NDK r26, rustup, Gradle 8.7+.  export ANDROID_HOME and ANDROID_NDK_HOME first.
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_NDK_HOME:?set ANDROID_NDK_HOME to your NDK r26 folder}"
rustup target add armv7-linux-androideabi
command -v cargo-ndk >/dev/null || cargo install cargo-ndk --locked
(cd rust && cargo test --locked)
(cd rust && cargo ndk -t armeabi-v7a --platform 26 -o ../app/src/main/jniLibs build --release --locked)
gradle :app:assembleDebug :app:assembleRelease
echo "APKs:"; ls -1 app/build/outputs/apk/*/*.apk
