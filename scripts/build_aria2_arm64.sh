#!/usr/bin/env bash
# Cross-compile a static-ish aria2 for Android arm64-v8a as libaria2c.so.
#
# Output: android/app/src/main/jniLibs/arm64-v8a/libaria2c.so (stripped PIE
# executable; shipped inside jniLibs and exec()d by Aria2EngineService).
#
# Dependencies (all SHA256-pinned, downloaded from official GitHub repos):
#   aria2 1.37.0, OpenSSL 3.5.9, zlib 1.3.2, expat 2.6.4
#
# Requirements: Android NDK (ANDROID_NDK_HOME or ANDROID_NDK_ROOT), cmake,
# autoconf/automake/libtool/pkg-config/gettext, make, curl.
#
# Usage: scripts/build_aria2_arm64.sh [output-path]
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUTPUT="${1:-$REPO_ROOT/android/app/src/main/jniLibs/arm64-v8a/libaria2c.so}"
WORK="${ARIA2_BUILD_DIR:-$REPO_ROOT/build/aria2-arm64}"
PREFIX="$WORK/prefix"
API_LEVEL="${ARIA2_ANDROID_API:-26}"

NDK="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}"
if [ -z "$NDK" ] || [ ! -d "$NDK" ]; then
  echo "ERROR: Android NDK not found (set ANDROID_NDK_HOME)" >&2
  exit 1
fi
TOOLCHAIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
if [ ! -d "$TOOLCHAIN" ]; then
  echo "ERROR: NDK llvm toolchain missing at $TOOLCHAIN" >&2
  exit 1
fi

export PATH="$TOOLCHAIN:$PATH"
export CC="aarch64-linux-android${API_LEVEL}-clang"
export CXX="aarch64-linux-android${API_LEVEL}-clang++"
export AR="llvm-ar"
export RANLIB="llvm-ranlib"
export STRIP="llvm-strip"
export PKG_CONFIG_PATH="$PREFIX/lib/pkgconfig:$PREFIX/lib64/pkgconfig"

mkdir -p "$WORK" "$PREFIX" "$(dirname "$OUTPUT")"

fetch() {
  local url="$1" dest="$2" sha256="$3"
  if [ -f "$dest" ]; then
    echo "-- found cached $(basename "$dest")"
  else
    echo "-- downloading $(basename "$dest")"
    curl -fSL --retry 3 --retry-delay 2 -o "$dest" "$url"
  fi
  echo "$sha256  $dest" | sha256sum -c -
}

echo "==> [1/5] sources (SHA256-verified)"
fetch "https://codeload.github.com/aria2/aria2/tar.gz/refs/tags/release-1.37.0" \
  "$WORK/aria2-1.37.0.tar.gz" \
  "9104878396cc30441976afdd3af9331ec51306fabf92fb82724c3b8fa7d72932"
fetch "https://codeload.github.com/openssl/openssl/tar.gz/refs/tags/openssl-3.5.9" \
  "$WORK/openssl-3.5.9.tar.gz" \
  "796831ec533bf41998eaaee9d632d921b8a69f57394fa4086ff01a941113d26d"
fetch "https://codeload.github.com/madler/zlib/tar.gz/refs/tags/v1.3.2" \
  "$WORK/zlib-1.3.2.tar.gz" \
  "b99a0b86c0ba9360ec7e78c4f1e43b1cbdf1e6936c8fa0f6835c0cd694a495a1"
fetch "https://codeload.github.com/libexpat/libexpat/tar.gz/refs/tags/R_2_6_4" \
  "$WORK/expat-2.6.4.tar.gz" \
  "372b18f6527d162fa9658f1c74d22a37429b82d822f5a1e1fc7e00f6045a06a2"

[ -d "$WORK/zlib" ] || { tar -xzf "$WORK/zlib-1.3.2.tar.gz" -C "$WORK"; mv "$WORK/zlib-1.3.2" "$WORK/zlib"; }
[ -d "$WORK/expat" ] || { tar -xzf "$WORK/expat-2.6.4.tar.gz" -C "$WORK"; mv "$WORK/libexpat-expat-R_2_6_4" "$WORK/expat"; }
[ -d "$WORK/openssl" ] || { tar -xzf "$WORK/openssl-3.5.9.tar.gz" -C "$WORK"; mv "$WORK"/*openssl-openssl-3.5.9* "$WORK/openssl" 2>/dev/null || mv "$WORK/openssl-openssl-3.5.9" "$WORK/openssl"; }
[ -d "$WORK/aria2" ] || { tar -xzf "$WORK/aria2-1.37.0.tar.gz" -C "$WORK"; mv "$WORK/aria2-release-1.37.0" "$WORK/aria2"; }

echo "==> [2/5] zlib (static)"
if [ ! -f "$PREFIX/lib/libz.a" ]; then
  (
    cd "$WORK/zlib"
    CHOST=aarch64-linux-android ./configure --static --prefix="$PREFIX"
    make -j"$(nproc)" clean >/dev/null 2>&1 || true
    make -j"$(nproc)"
    make install
  )
fi

echo "==> [3/5] expat (static, CMake + NDK toolchain)"
if [ ! -f "$PREFIX/lib/libexpat.a" ] && [ ! -f "$PREFIX/lib64/libexpat.a" ]; then
  cmake -S "$WORK/expat" -B "$WORK/expat/build" \
    -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM="android-${API_LEVEL}" \
    -DEXPAT_SHARED_LIBS=OFF -DEXPAT_BUILD_TOOLS=OFF \
    -DEXPAT_BUILD_EXAMPLES=OFF -DEXPAT_BUILD_TESTS=OFF \
    -DEXPAT_BUILD_DOCS=OFF -DCMAKE_INSTALL_PREFIX="$PREFIX" \
    -DCMAKE_BUILD_TYPE=Release
  cmake --build "$WORK/expat/build" -j"$(nproc)" --target install
fi

echo "==> [4/5] OpenSSL (static)"
if [ ! -f "$PREFIX/lib/libssl.a" ] && [ ! -f "$PREFIX/lib64/libssl.a" ]; then
  (
    cd "$WORK/openssl"
    ./Configure android-arm64 no-shared no-tests no-ui-console no-comp \
      no-docs no-module --prefix="$PREFIX" --openssldir="$PREFIX/ssl"
    make -j"$(nproc)"
    make install_sw
  )
fi

echo "==> [5/5] aria2 (static, no GUI deps)"
if [ ! -f "$WORK/aria2/src/aria2c" ]; then
  (
    cd "$WORK/aria2"
    if [ ! -f configure ]; then
      autoreconf -i
    fi
    LIBDIR_FLAG=""
    [ -d "$PREFIX/lib64" ] && LIBDIR_FLAG="--with-libz=$PREFIX"
    ./configure --host=aarch64-linux-android --build="$(gcc -dumpmachine 2>/dev/null || echo x86_64-pc-linux-gnu)" \
      --prefix="$PREFIX" --enable-static --disable-shared --disable-nls \
      --without-libxml2 --with-libexpat --with-libz="$PREFIX" --with-openssl="$PREFIX" \
      --without-gnutls --without-libgcrypt --without-libssh2 --without-sqlite3 \
      --without-libuv --without-libcares $LIBDIR_FLAG \
      CFLAGS="-O2 -fPIC" CXXFLAGS="-O2 -fPIC -D__ANDROID_API__=${API_LEVEL}" \
      LDFLAGS="-static-libstdc++ -L$PREFIX/lib -L$PREFIX/lib64"
    make -j"$(nproc)"
  )
fi

mkdir -p "$(dirname "$OUTPUT")"
cp "$WORK/aria2/src/aria2c" "$OUTPUT"
"$STRIP" --strip-unneeded "$OUTPUT" || true

echo "==> verifying"
file "$OUTPUT" || true
readelf -h "$OUTPUT" | grep -E "Machine|Type" || true
readelf -d "$OUTPUT" | grep NEEDED || echo "(no dynamic dependencies beyond bionic)"
if readelf -h "$OUTPUT" | grep -qv AArch64; then
  echo "ERROR: output is not an AArch64 ELF" >&2
  exit 1
fi
SIZE="$(stat -c%s "$OUTPUT")"
if [ "$SIZE" -lt 500000 ]; then
  echo "ERROR: $OUTPUT is suspiciously small ($SIZE bytes)" >&2
  exit 1
fi
echo "==> ok: $OUTPUT ($SIZE bytes)"
