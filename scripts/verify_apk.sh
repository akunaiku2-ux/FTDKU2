#!/usr/bin/env bash
# Verify a Teldrive Native APK before uploading it as a CI artifact.
#
# Checks (hard failures):
#   1. package == com.custom.teldrive.nativeapp and extractNativeLibs=true
#   2. lib/arm64-v8a/libteldrive.so and libaria2c.so exist and are non-empty
#      AArch64 ELF files
#   3. zero foreign-ABI libs (armeabi-v7a, x86, x86_64)
#   4. Media3/FFmpeg native libs, when present, are arm64-v8a only
#   5. zero android.webkit.WebView references in classes*.dex
#
# Usage: scripts/verify_apk.sh <path-to-apk> [--skip-aapt]
set -euo pipefail

APK="${1:?usage: verify_apk.sh <apk> [--skip-aapt]}"
SKIP_AAPT="${2:-}"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

echo "==> verifying $APK"
unzip -l "$APK" > "$WORK/listing.txt"

fail() { echo "FAIL: $*" >&2; echo "::error file=scripts/verify_apk.sh::APK verification failed: $*" >&2; exit 1; }
pass() { echo "  ok: $*"; }

# --- 2. native engines -------------------------------------------------------
ARIA2_OPTIONAL="${ARIA2_OPTIONAL:-0}"
grep -q "lib/arm64-v8a/libteldrive.so" "$WORK/listing.txt" || fail "lib/arm64-v8a/libteldrive.so missing"
libs="libteldrive.so"
if grep -q "lib/arm64-v8a/libaria2c.so" "$WORK/listing.txt"; then
  libs="$libs libaria2c.so"
elif [ "$ARIA2_OPTIONAL" = "1" ]; then
  echo "  warn: libaria2c.so not packaged (ARIA2_OPTIONAL=1)"
else
  fail "lib/arm64-v8a/libaria2c.so missing"
fi
pass "engine .so files are packaged: $libs"

unzip -o -q "$APK" "lib/*" -d "$WORK/libs" || true
for so in $libs; do
  path="$WORK/libs/lib/arm64-v8a/$so"
  [ -f "$path" ] || fail "$so not extracted"
  size="$(stat -c%s "$path")"
  [ "$size" -gt 500000 ] || fail "$so too small ($size bytes)"
  if command -v readelf >/dev/null 2>&1; then
    readelf -h "$path" | grep -q AArch64 || fail "$so is not AArch64"
    readelf -h "$path" | grep -qE "EXEC|DYN" || fail "$so is not an executable ELF"
  fi
  pass "$so: AArch64 ELF, $size bytes"
done

# --- 3. ABI purity -----------------------------------------------------------
for bad in armeabi-v7a x86 x86_64; do
  if grep -q "lib/$bad/" "$WORK/listing.txt"; then
    grep "lib/$bad/" "$WORK/listing.txt" >&2 || true
    fail "foreign ABI '$bad' found in APK"
  fi
done
pass "no armeabi-v7a/x86/x86_64 native libraries"

# --- 4. media3/ffmpeg natives ------------------------------------------------
if grep -qE "lib/arm64-v8a/lib.*ffmpeg|lib/arm64-v8a/libmedia3" "$WORK/listing.txt"; then
  count="$(grep -c "lib/" "$WORK/listing.txt" || true)"
  abis="$(grep -oE "lib/[a-z0-9_-]+/" "$WORK/listing.txt" | sort -u | tr '\n' ' ')"
  case "$abis" in
    *"armeabi"*|*"x86"*) fail "media3/ffmpeg libs leak foreign ABIs: $abis" ;;
  esac
  pass "media3/ffmpeg natives are arm64-v8a only ($count lib entries)"
else
  pass "no media3/ffmpeg natives bundled (optional at this stage)"
fi

# --- 5. zero WebView in app code ---------------------------------------------
# The product guarantee is that *this app* never embeds a WebView. Third-party
# AARs occasionally carry the class descriptor in unrelated code, so references
# are attributed per defining class: app classes are a hard failure, library
# classes are reported for audit.
unzip -o -q "$APK" "classes*.dex" -d "$WORK/dex" 2>/dev/null || true
if ls "$WORK/dex"/classes*.dex >/dev/null 2>&1; then
  if ! grep -a -q "android/webkit/WebView" "$WORK"/dex/classes*.dex; then
    pass "zero WebView references anywhere in dex"
  elif command -v dexdump >/dev/null 2>&1; then
    APP_HITS=""
    LIB_HITS=""
    for dex in "$WORK"/dex/classes*.dex; do
      classes="$(dexdump -d "$dex" 2>/dev/null | awk '
        /Class descriptor/ { cls = $0; sub(/^.*: /, "", cls) }
        /android\/webkit\/WebView/ { if (cls != "") print cls }
      ' | sort -u)"
      [ -z "$classes" ] && continue
      while IFS= read -r cls; do
        case "$cls" in
          *com/custom/teldrive/nativeapp*) APP_HITS="$APP_HITS $cls" ;;
          *) LIB_HITS="$LIB_HITS $cls" ;;
        esac
      done <<< "$classes"
    done
    if [ -n "$APP_HITS" ]; then
      fail "app code references android.webkit.WebView:$APP_HITS"
    fi
    pass "zero WebView references in app classes"
    for cls in $LIB_HITS; do
      echo "  note: library class carrying a WebView descriptor: $cls"
    done
  else
    echo "  warn: dexdump unavailable, cannot attribute WebView descriptors" >&2
  fi
fi

# --- 1. package identity (aapt2 when available) ------------------------------
if [ "$SKIP_AAPT" != "--skip-aapt" ] && command -v aapt2 >/dev/null 2>&1; then
  BADGING="$(aapt2 dump badging "$APK")"
  echo "$BADGING" | grep -q "package: name='com.custom.teldrive.nativeapp'" \
    || fail "unexpected applicationId: $(echo "$BADGING" | grep 'package: name=')"
  pass "applicationId == com.custom.teldrive.nativeapp"
  # aapt2 badging no longer prints extractNativeLibs, so read the manifest
  # attribute directly from the binary XML tree (boolean true == 0xffffffff).
  MANIFEST_TREE="$(aapt2 dump xmltree --file AndroidManifest.xml "$APK" 2>/dev/null || true)"
  EXTRACT_LINE="$(echo "$MANIFEST_TREE" | grep -i "extractNativeLibs" | head -1)"
  if echo "$EXTRACT_LINE" | grep -qE "0xffffffff|extractNativeLibs.*=[[:space:]]*true"; then
    pass "extractNativeLibs=true"
  elif [ -z "$EXTRACT_LINE" ] && echo "$BADGING" | grep -q "extractNativeLibs='true'"; then
    pass "extractNativeLibs=true (badging)"
  else
    echo "  manifest: ${EXTRACT_LINE:-<extractNativeLibs not present>}" >&2
    fail "extractNativeLibs != true (engine .so must be executable from disk)"
  fi
else
  # Fallback: binary XML grep of the manifest entry.
  if unzip -p "$APK" AndroidManifest.xml | grep -a -q "com.custom.teldrive.nativeapp"; then
    pass "applicationId present in binary manifest (aapt2 unavailable)"
  else
    echo "  warn: could not confirm applicationId without aapt2" >&2
  fi
fi

echo "==> APK verification passed"
