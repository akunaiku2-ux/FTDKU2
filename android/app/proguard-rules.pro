# ============================================================
# Teldrive Native — R8 full-mode keep rules
# assembleRelease MUST NOT crash: every reflection/serialization
# target is covered below. See .agents/skills/android-native-security-r8.
# ============================================================

# ---- Kotlin serialization (OpenAPI DTOs, Aria2 JSON-RPC DTOs) ----
-keepattributes *Annotation*, InnerClasses, EnclosingMethod, Signature
-keep,includedescriptorclasses class com.custom.teldrive.nativeapp.**$$serializer { *; }
-keepclassmembers class com.custom.teldrive.nativeapp.** {
    *** Companion;
    *** INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class com.custom.teldrive.nativeapp.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-dontwarn kotlinx.serialization.**

# ---- Room (entities, DAOs, database) ----
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep @androidx.room.Entity class com.custom.teldrive.nativeapp.data.local.** { *; }
-keep class com.custom.teldrive.nativeapp.data.local.** { *; }
-keep class androidx.room.paging.** { *; }
-dontwarn androidx.room.paging.**

# ---- Koin (modules/factories resolved reflectively) ----
-keep class com.custom.teldrive.nativeapp.di.** { *; }
-keep class org.koin.** { *; }
-dontwarn org.koin.**

# ---- Media3 / FFmpeg JNI bridge ----
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**
-keep class * implements androidx.media3.decoder.Decoder { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# ---- App engine wrappers (process control, no reflection but JNI-adjacent) ----
-keep class com.custom.teldrive.nativeapp.engine.** { *; }
-keep class com.custom.teldrive.nativeapp.service.** { *; }

# ---- OkHttp / Okio ----
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class okhttp3.internal.publicsuffix.PublicSuffixDatabase { *; }

# ---- Coroutines ----
-dontwarn kotlinx.coroutines.**
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}

# ---- Biometric / Keystore helpers ----
-keep class androidx.biometric.** { *; }
-keep class com.custom.teldrive.nativeapp.crypto.** { *; }

# ---- Enums used in @Serializable models keep valuesOf ----
-keepclassmembers enum com.custom.teldrive.nativeapp.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# ---- Line numbers for readable crash traces (release debugging aid) ----
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
