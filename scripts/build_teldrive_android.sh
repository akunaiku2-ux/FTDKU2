#!/usr/bin/env bash
# Build the teldrive Go engine as an Android-executable PIE named
# libteldrive.so for android/app/src/main/jniLibs/arm64-v8a/.
#
# The "executable named lib*.so inside jniLibs" trick (Termux-style) lets the
# APK carry the engine through the Play packaging pipeline; the app extracts it
# via extractNativeLibs=true and exec()s it from nativeLibraryDir.
#
# Usage: scripts/build_teldrive_android.sh [output-path]
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUTPUT="${1:-$REPO_ROOT/android/app/src/main/jniLibs/arm64-v8a/libteldrive.so}"
mkdir -p "$(dirname "$OUTPUT")"

VERSION="$(git -C "$REPO_ROOT" describe --tags --always --dirty 2>/dev/null || echo dev)"
COMMIT="$(git -C "$REPO_ROOT" rev-parse --short HEAD 2>/dev/null || echo unknown)"
DATE="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
LDFLAGS="-s -w -X main.version=${VERSION} -X main.commit=${COMMIT} -X main.date=${DATE}"

cd "$REPO_ROOT"

echo "==> go vet (quick static check)"
go vet ./internal/androidmode/... ./cmd/... || true

echo "==> building libteldrive.so (android/arm64, CGO disabled)"
if CGO_ENABLED=0 GOOS=android GOARCH=arm64 go build -trimpath -ldflags="$LDFLAGS" -o "$OUTPUT" ./cmd/teldrive; then
  echo "==> built with GOOS=android"
else
  echo "==> GOOS=android failed, falling back to GOOS=linux PIE"
  CGO_ENABLED=0 GOOS=linux GOARCH=arm64 go build -buildmode=pie -trimpath -ldflags="$LDFLAGS" -o "$OUTPUT" ./cmd/teldrive
fi

echo "==> verifying ELF"
if command -v readelf >/dev/null 2>&1; then
  readelf -h "$OUTPUT" | grep -E "Machine|Type"
fi
if command -v file >/dev/null 2>&1; then
  file "$OUTPUT"
fi
SIZE="$(stat -c%s "$OUTPUT")"
if [ "$SIZE" -lt 1000000 ]; then
  echo "ERROR: $OUTPUT is suspiciously small ($SIZE bytes)" >&2
  exit 1
fi
echo "==> ok: $OUTPUT ($SIZE bytes)"
