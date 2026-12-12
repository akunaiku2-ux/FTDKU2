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
set -Eeuo pipefail

# Surface the exact failing command as a CI annotation so build breaks are
# diagnosable without downloading logs.
trap 'code=$?; echo "ERROR: ${BASH_SOURCE[0]}:${LINENO}: command failed (exit $code): ${BASH_COMMAND}" >&2; echo "::error file=scripts/build_aria2_arm64.sh,line=${LINENO}::aria2 build failed (exit ${code}): ${BASH_COMMAND}" >&2' ERR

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

stage() { printf "== %s (+%ss since start)\n" "$*" "$(( SECONDS - START ))"; }
START=SECONDS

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

echo "==> [0/5] toolchain preflight"
# `autoreconf` needs libtoolize (not the `libtool` driver) and autopoint.
missing=""
for tool in autoreconf automake libtoolize pkg-config make cmake curl; do
  command -v "$tool" >/dev/null 2>&1 || missing="$missing $tool"
done
if [ -n "$missing" ]; then
  echo "-- installing missing build tools:$missing"
  if command -v apt-get >/dev/null 2>&1; then
    SUDO=""
    if [ "$(id -u)" != "0" ]; then SUDO="sudo"; fi
    $SUDO apt-get update -qq || echo "warn: apt-get update failed, using preinstalled tools"
    $SUDO DEBIAN_FRONTEND=noninteractive apt-get install -y -qq --no-install-recommends \
      autoconf automake libtool libtool-bin pkg-config gettext make cmake curl \
      || echo "warn: apt-get install failed, using preinstalled tools"
    # autopoint ships in gettext on most distros but not all; it is optional.
    $SUDO DEBIAN_FRONTEND=noninteractive apt-get install -y -qq --no-install-recommends autopoint \
      >/dev/null 2>&1 || true
  fi
  still_missing=""
  for tool in $missing; do
    command -v "$tool" >/dev/null 2>&1 || still_missing="$still_missing $tool"
  done
  if [ -n "$still_missing" ]; then
    echo "ERROR: build tools unavailable:$still_missing" >&2
    exit 1
  fi
fi

echo "==> [1/5] sources (SHA256-verified)"
stage "==> [1/5] sources (SHA256-verified)"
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

# GitHub codeload tarballs nest everything under a single "<name>-<tag>" dir
# whose exact spelling varies per project, so detect it instead of guessing.
extract() {
  local archive="$1" destdir="$2" top
  if [ -d "$WORK/$destdir" ]; then
    echo "-- $destdir already extracted"
    return 0
  fi
  # `head` closes the pipe early, so `tar` dies with SIGPIPE; with pipefail that
  # would abort the whole script, hence the explicit `|| true`.
  top="$(tar -tzf "$archive" 2>/dev/null | head -n1 | cut -d/ -f1 || true)"
  if [ -z "$top" ]; then
    echo "ERROR: cannot determine top-level dir of $archive" >&2
    return 1
  fi
  tar -xzf "$archive" -C "$WORK"
  if [ "$top" != "$destdir" ]; then
    rm -rf "${WORK:?}/$destdir"
    mv "$WORK/$top" "$WORK/$destdir"
  fi
  echo "-- extracted $destdir (from $top)"
}
extract "$WORK/zlib-1.3.2.tar.gz" zlib
extract "$WORK/expat-2.6.4.tar.gz" expat
extract "$WORK/openssl-3.5.9.tar.gz" openssl
extract "$WORK/aria2-1.37.0.tar.gz" aria2

echo "==> [2/5] zlib (static)"
stage "==> [2/5] zlib (static)"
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
stage "==> [3/5] expat (static, CMake + NDK toolchain)"
if [ ! -f "$PREFIX/lib/libexpat.a" ] && [ ! -f "$PREFIX/lib64/libexpat.a" ]; then
  # libexpat keeps its CMake project one level down (repo root -> expat/).
  EXPAT_SRC="$WORK/expat"
  if [ ! -f "$EXPAT_SRC/CMakeLists.txt" ] && [ -f "$EXPAT_SRC/expat/CMakeLists.txt" ]; then
    EXPAT_SRC="$EXPAT_SRC/expat"
  fi
  echo "-- expat source: $EXPAT_SRC"
  cmake -S "$EXPAT_SRC" -B "$WORK/expat-build" \
    -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM="android-${API_LEVEL}" \
    -DEXPAT_SHARED_LIBS=OFF -DEXPAT_BUILD_TOOLS=OFF \
    -DEXPAT_BUILD_EXAMPLES=OFF -DEXPAT_BUILD_TESTS=OFF \
    -DEXPAT_BUILD_DOCS=OFF -DCMAKE_INSTALL_PREFIX="$PREFIX" \
    -DCMAKE_BUILD_TYPE=Release
  cmake --build "$WORK/expat-build" -j"$(nproc)" --target install
fi

echo "==> [4/5] OpenSSL (static)"
stage "==> [4/5] OpenSSL (static)"
if [ ! -f "$PREFIX/lib/libssl.a" ] && [ ! -f "$PREFIX/lib64/libssl.a" ]; then
  (
    cd "$WORK/openssl"
    ANDROID_NDK_ROOT="$NDK" ANDROID_NDK_HOME="$NDK" \
      ./Configure android-arm64 no-shared no-tests no-module no-comp \
      --prefix="$PREFIX" --openssldir="$PREFIX/ssl"
    make -j"$(nproc)" build_sw
    make install_sw
  )
fi

echo "==> [5/5] aria2 (static, no GUI deps)"
# Supply dependency flags directly: cross pkg-config often refuses to inspect a
# target sysroot, and PKG_CHECK_MODULES honours these env vars verbatim.
export OPENSSL_CFLAGS="-I$PREFIX/include"
export OPENSSL_LIBS="-L$PREFIX/lib -L$PREFIX/lib64 -lssl -lcrypto"
export ZLIB_CFLAGS="-I$PREFIX/include"
export ZLIB_LIBS="-L$PREFIX/lib -L$PREFIX/lib64 -lz"
export EXPAT_CFLAGS="-I$PREFIX/include"
export EXPAT_LIBS="-L$PREFIX/lib -L$PREFIX/lib64 -lexpat"
export PKG_CONFIG_LIBDIR="$PREFIX/lib/pkgconfig:$PREFIX/lib64/pkgconfig"
echo "-- pre-set OPENSSL/ZLIB/EXPAT flags (pkg-config bypass)"
stage "==> [5/5] aria2 (static, no GUI deps)"
if [ ! -f "$WORK/aria2/src/aria2c" ]; then
  (
    cd "$WORK/aria2"
    if [ ! -f configure ]; then
      if ! command -v autopoint >/dev/null 2>&1; then
        # autopoint bootstraps gettext's po/ machinery for configure. The
        # Android daemon is built with --disable-nls, so drop i18n from the
        # build system instead of pulling autopoint in.
        echo "-- autopoint missing: stripping gettext/i18n from aria2 build files"
        sed -i -E 's/^([[:space:]]*)(AM_GNU_GETTEXT|AM_ICONV)/dnl \1\2/' configure.ac
        sed -i -E '/po\/Makefile.in/d' configure.ac
        sed -i -E 's/^(SUBDIRS[[:space:]]*=[[:space:]]*.*)[[:space:]]+po\b/\1/' Makefile.am
        sed -i -E '/^[[:space:]]*po[[:space:]]*\\?$/d' Makefile.am
        rm -rf po
      fi
      autoreconf -i
    fi
    # With gettext removed (no autopoint) the intl placeholders would survive
    # into the generated Makefiles and break linking; blank them out.
    find . -name 'Makefile.in' -print0 2>/dev/null | xargs -0 -r sed -i \
      -e 's/@LTLIBINTL@//g' -e 's/@LIBINTL@//g' -e 's/@INTLLIBS@//g' \
      -e 's/@LTLIBICONV@//g' -e 's/@LIBICONV@//g' -e 's/@INTL_MACOSX_LIBS@//g' \
      -e 's/@POSUB@//g' 
    ./configure --host=aarch64-linux-android --build="$(gcc -dumpmachine 2>/dev/null || echo x86_64-pc-linux-gnu)" \
      --prefix="$PREFIX" --enable-static --disable-shared --disable-nls \
      --without-libxml2 --with-libexpat --with-libz --with-openssl \
      --without-gnutls --without-libgcrypt --without-libssh2 --without-sqlite3 \
      --without-libuv --without-libcares \
      CFLAGS="-O2 -fPIC" CXXFLAGS="-O2 -fPIC -D__ANDROID_API__=${API_LEVEL}" \
      LDFLAGS="-static-libstdc++ -L$PREFIX/lib -L$PREFIX/lib64"
    make -j"$(nproc)"
  )
fi

mkdir -p "$(dirname "$OUTPUT")"
cp "$WORK/aria2/src/aria2c" "$OUTPUT"
"$STRIP" --strip-unneeded "$OUTPUT" || true

echo "==> verifying"
stage "==> verifying"
file "$OUTPUT" || true
readelf -h "$OUTPUT" | grep -E "Machine|Type" || true
readelf -d "$OUTPUT" | grep NEEDED || echo "(no dynamic dependencies beyond bionic)"
if ! readelf -h "$OUTPUT" | grep -q AArch64; then
  echo "ERROR: output is not an AArch64 ELF" >&2
  exit 1
fi
SIZE="$(stat -c%s "$OUTPUT")"
if [ "$SIZE" -lt 500000 ]; then
  echo "ERROR: $OUTPUT is suspiciously small ($SIZE bytes)" >&2
  exit 1
fi
echo "==> ok: $OUTPUT ($SIZE bytes)"
