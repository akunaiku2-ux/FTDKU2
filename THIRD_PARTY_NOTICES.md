# Third-Party Notices

This repository contains or references the following third-party software.

## tgdrive/teldrive (Go backend)

- Source: https://github.com/tgdrive/teldrive (v2.0.x, imported at tag `2.0.9`)
- License: upstream ships **without an explicit LICENSE file** — see
  [`LICENSES/teldrive-NOTICE.md`](LICENSES/teldrive-NOTICE.md).
- The Go server code under `cmd/`, `internal/`, `db/`, `openapi/`, `typespec/`, and `ui/`
  derives from teldrive. Confirm redistribution rights with the teldrive authors before
  distributing the combined work.

## Mahmud0808/TeleDrive (Android UI reference)

- Source: https://github.com/Mahmud0808/TeleDrive
- License: **Apache-2.0** (Copyright DrDisagree / Mahmud).
- Used as a *design and build-technique reference only*: Material 3 Expressive color/
  type/shape system, 5-tab navigation, file-action bottom sheets, Media3 player
  interactions, and the proven FFmpeg-Media3 decoder build steps in
  `.github/actions/build-ffmpeg-decoder/action.yml` (adapted with changes: cache keys,
  paths, and media3 version resolution). No source files were copied verbatim into
  `android/`; the native client in this repository is an independent implementation.
- The Apache-2.0 license text applies to the adapted build action and to UI concepts
  documented in `THIRD_PARTY_NOTICES.md`.

## aria2

- Source: https://github.com/aria2/aria2 (built from source by
  `scripts/build_aria2_arm64.sh`, pinned + SHA256-verified)
- License: **GPL-2.0-or-later**. The `libaria2c.so` binary is distributed as a separate
  executable component bundled inside the APK's `lib/arm64-v8a/`; it is not linked into
  the GPL-free portions of the app. Source for the exact built version is available at
  the pinned upstream tag.

## FFmpeg (via androidx/media3 `decoder_ffmpeg` extension)

- Source: https://git.ffmpeg.org/ffmpeg.git (pinned release tag) + https://github.com/androidx/media
  (`libraries/decoder_ffmpeg`)
- License: FFmpeg under **LGPL-2.1-or-later** with the configured decoders
  (`ac3 eac3 dca` — no GPL-only components); media3 extension **Apache-2.0**.
  Built by CI into `~/.m2` and packaged only in `arm64-v8a`.

## Go module dependencies

All Go modules listed in `go.mod` retain their upstream licenses (MIT/BSD/Apache-2.0/
ISC/MPL-2.0 as applicable). Run `go-licenses` for a full report if you redistribute.

## Kotlin/Android dependencies

All Maven artifacts resolved from `android/gradle/libs.versions.toml`
(AndroidX Apache-2.0, Kotlin Apache-2.0, OkHttp Apache-2.0, Coil Apache-2.0,
Koin Apache-2.0, etc.).
