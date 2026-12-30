#!/bin/sh
# Builds libsibau_asr.so (tinyasr + the JNI bridge) into app/src/main/jniLibs. Git Bash / Linux / macOS.
# Needs Rust (rustup target add aarch64-linux-android) and the Android NDK (ANDROID_NDK_HOME).
set -e
cd "$(dirname "$0")"
REV=${TINYASR_REV:-c2e03f26442ab2e4b9e14c3919a85eede2f86d84}
NDK=${ANDROID_NDK_HOME:-$HOME/dev/android-sdk/ndk/27.2.12479018}
SRC=${TINYASR_DIR:-build/tinyasr}

if [ ! -f "$SRC/Cargo.toml" ]; then
  # Source files only: the repository also holds over 1 GB of models.
  files=$(curl -sfL "https://api.github.com/repos/dkaraush/tinyasr/git/trees/$REV?recursive=1" |
    grep -o '"path": *"[^"]*"' | cut -d'"' -f4 | grep -E '^(src|include)/.*\.[a-z0-9]+$|^(Cargo.toml|LICENSE)$')
  for f in $files; do
    curl -sfL --create-dirs -o "$SRC/$f" "https://raw.githubusercontent.com/dkaraush/tinyasr/$REV/$f"
  done
fi

(cd "$SRC" && cargo build --release --features c-api --target aarch64-linux-android --lib)

case "$(uname -s)" in
  MINGW*|MSYS*) CC="$NDK/toolchains/llvm/prebuilt/windows-x86_64/bin/aarch64-linux-android26-clang.cmd" ;;
  Darwin)       CC="$NDK/toolchains/llvm/prebuilt/darwin-x86_64/bin/aarch64-linux-android26-clang" ;;
  *)            CC="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang" ;;
esac
OUT=../app/src/main/jniLibs/arm64-v8a
mkdir -p "$OUT"
"$CC" -shared -fPIC -O2 -I"$SRC/include" sibau_asr.c "$SRC/target/aarch64-linux-android/release/libtinyasr.a" \
  -o "$OUT/libsibau_asr.so" -lm -ldl -llog -Wl,-z,max-page-size=16384 -Wl,--gc-sections -s
ls -l "$OUT/libsibau_asr.so"
