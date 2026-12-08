#!/usr/bin/env bash
set -euo pipefail

export PATH="$HOME/.cargo/bin:$PATH"
ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
RUST_DIR="$ROOT_DIR/rust"

NDK_DIR="${ANDROID_NDK_HOME:-$HOME/Library/Android/sdk/ndk/28.2.13676358}"
if [ ! -d "$NDK_DIR" ]; then
  NDK_DIR="$(ls -d "$HOME/Library/Android/sdk/ndk/"* | sort -V | tail -n1)"
fi

TOOLCHAIN="$NDK_DIR/toolchains/llvm/prebuilt/darwin-x86_64/bin"
API=26

build_abi() {
  local RUST_TARGET="$1"
  local ABI="$2"
  local CLANG_PREFIX="$3"

  echo "=== Building Rust crates for $ABI ($RUST_TARGET) ==="
  local CC_VAR="CC_${RUST_TARGET//-/_}"
  local AR_VAR="AR_${RUST_TARGET//-/_}"
  local LINKER_VAR="CARGO_TARGET_$(echo "$RUST_TARGET" | tr '[:lower:]-' '[:upper:]_')_LINKER"

  export "$CC_VAR=$TOOLCHAIN/${CLANG_PREFIX}${API}-clang"
  export "$AR_VAR=$TOOLCHAIN/llvm-ar"
  export "$LINKER_VAR=$TOOLCHAIN/${CLANG_PREFIX}${API}-clang"

  cargo build --manifest-path "$RUST_DIR/Cargo.toml" --release --target "$RUST_TARGET"

  local TARGET_OUT="$RUST_DIR/target/$RUST_TARGET/release"
  mkdir -p "$ROOT_DIR/audio-dsp/src/main/jniLibs/$ABI"
  mkdir -p "$ROOT_DIR/usbaudio/src/main/jniLibs/$ABI"
  mkdir -p "$ROOT_DIR/app/src/main/jniLibs/$ABI"

  cp "$TARGET_OUT/libecho_dsp.so" "$ROOT_DIR/audio-dsp/src/main/jniLibs/$ABI/libecho_dsp.so"
  cp "$TARGET_OUT/libusbaudio_driver.so" "$ROOT_DIR/usbaudio/src/main/jniLibs/$ABI/libusbaudio_driver.so"
  cp "$TARGET_OUT/libecho_metadata.so" "$ROOT_DIR/app/src/main/jniLibs/$ABI/libecho_metadata.so"
}

build_abi "aarch64-linux-android" "arm64-v8a" "aarch64-linux-android"
build_abi "armv7-linux-androideabi" "armeabi-v7a" "armv7a-linux-androideabi"
build_abi "x86_64-linux-android" "x86_64" "x86_64-linux-android"
build_abi "i686-linux-android" "x86" "i686-linux-android"

echo "=== All Rust Android ABIs built successfully ==="
