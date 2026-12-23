# --- libmpv JNI callbacks (called directly from Rust/C native code) ---
-keep class dev.jdtech.mpv.MPVLib { *; }
-keep interface dev.jdtech.mpv.MPVLib$EventObserver { *; }
-keep interface dev.jdtech.mpv.MPVLib$LogObserver { *; }
-keep class dev.jdtech.mpv.MpvNode { *; }
-keep class dev.jdtech.mpv.MpvNode$* { *; }
-keep interface dev.jdtech.mpv.MpvStream { *; }
-keep interface dev.jdtech.mpv.MpvStreamProvider { *; }
-keep class dev.jdtech.mpv.MpvException { *; }

# --- Room ---
-keep class * extends androidx.room.RoomDatabase { *; }
-dontwarn androidx.room.paging.**

# --- Coroutines ---
-dontwarn java.lang.instrument.**
-dontwarn sun.misc.**

# --- SMBJ & BouncyCastle (reflection-based crypto/auth providers) ---
-keep class com.hierynomus.** { *; }
-dontwarn com.hierynomus.**
-dontwarn org.bouncycastle.**
-dontwarn net.engio.mbassy.**
-dontwarn org.slf4j.**
-dontwarn javax.security.**
-dontwarn java.beans.**

# --- Biometric & Media3 ---
-keep class androidx.biometric.** { *; }
-dontwarn androidx.media3.**

# --- Coil 3 ---
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
