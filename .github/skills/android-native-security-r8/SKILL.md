---
name: android-native-security-r8
description: Security and release-stability rules for the Teldrive native app - Android Keystore, Android 14-16 foregroundServiceType, W^X jniLibs policy, loopback network_security_config, FLAG_SECURE, biometric lock, and R8/ProGuard keep rules that keep assembleRelease crash-free. Use for security, manifest, or release-build work.
---

# Android Native Security & R8 — Teldrive Native

## Secrets & keys

- All profile secrets (Neon URL credentials, `apiHash`, JWT signing key, bot tokens) go
  through `KeystoreManager` (AES-256-GCM, AndroidKeyStore, key never leaves secure
  hardware; `setUserAuthenticationRequired` for the app-lock key).
- Encrypted DataStore stores only ciphertext + IV; Room stores only encrypted blobs.
  Plain secrets never appear in logs, crash reports, or notification text.
- CI/keystores: signing uses GitHub Secrets (`KEYSTORE`, `KEYSTORE_PASSWORD`,
  `KEY_ALIAS`, `KEY_PASSWORD`); missing secrets ⇒ unsigned-but-installable release APK.
  `.jks`/`.keystore` files are gitignored.

## Platform hardening (Android 14–16)

- Every `ForegroundService` declares `android:foregroundServiceType="dataSync"`
  (`Aria2EngineService`, upload/download workers) and requests
  `FOREGROUND_SERVICE_DATA_SYNC`. On Android 15+ call `startForeground` promptly with
  the type-safe overloads.
- **W^X jniLibs**: `libteldrive.so`/`libaria2c.so` are *executables* shipped in
  `jniLibs/arm64-v8a/` (Termux-style PIE trick) with `extractNativeLibs=true` +
  `useLegacyPackaging`. Never ship writable/executable dex or scripts.
- `network_security_config`: cleartext only to `127.0.0.1`/`localhost` (the embedded
  engine); all external traffic TLS with system + user CAs. Custom TrustManager code is
  forbidden.
- `FLAG_SECURE` toggle (Settings) for screenshots/recording protection; BiometricGate
  (BiometricPrompt, `BIOMETRIC_STRONG | DEVICE_CREDENTIAL`) before any profile opens.
- Exported components are explicit; `FileProvider` authority is
  `${applicationId}.fileprovider` and grants scoped, revocable URIs only.

## R8 / ProGuard (assembleRelease must not crash)

`android/app/proguard-rules.pro` covers:

- `@Keep` on all kotlinx.serialization DTOs (OpenAPI models, Aria2 JSON-RPC models) +
  `-keepclassmembers` for `Companion` serializers.
- Room: keep entities/DAOs (`-keep class * extends androidx.room.RoomDatabase`), schema
  export location kept out of the APK.
- Koin modules/factories referenced reflectively.
- Media3/FFmpeg: keep `androidx.media3.**`, FFmpeg JNI bridge classes, and native method
  owners; `-dontwarn` only for documented, unreachable desktop-only classes.
- Retrofit/OkHttp/kotlinx.serialization generic signatures kept where reflection reads
  them.

CI runs `assembleRelease` (R8 full mode) on every PR and installs nothing — a green R8
build + `verify_apk.sh` is the release gate.

## verify_apk.sh gate

- `package: name='com.custom.teldrive.nativeapp'`, `extractNativeLibs='true'`
- `lib/arm64-v8a/` contains `libteldrive.so` + `libaria2c.so` as valid aarch64 ELFs
- **zero** `armeabi-v7a`/`x86`/`x86_64` libs; **zero** `WebView` references in dex
- Media3/FFmpeg libs present and `arm64-v8a` only.
