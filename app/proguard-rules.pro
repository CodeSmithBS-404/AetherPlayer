# --- libmpv & midasvo JNI callbacks ---
-keep class dev.jdtech.mpv.** { *; }
-keep class is.xyz.mpv.** { *; }
-dontwarn is.xyz.mpv.**
-keep class io.github.midasvo.** { *; }
-keep interface dev.jdtech.mpv.MPVLib$EventObserver { *; }
-keep interface dev.jdtech.mpv.MPVLib$LogObserver { *; }
-keep interface dev.jdtech.mpv.MpvStream { *; }
-keep interface dev.jdtech.mpv.MpvStreamProvider { *; }

# --- AetherNative C++20 + Oboe NDK Bridge & Compose Models ---
-keep class com.aether.player.core.nativebridge.AetherNativeBridge { *; }
-keep class com.aether.player.core.model.** { *; }

# --- Room DB entities & DAOs ---
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class com.aether.player.data.local.** { *; }
-dontwarn androidx.room.paging.**

# --- DataStore ---
-keep class androidx.datastore.** { *; }
-dontwarn androidx.datastore.**

# --- Media3 & Biometric ---
-keep class androidx.media3.** { *; }
-keep class androidx.biometric.** { *; }
-dontwarn androidx.media3.**

# --- SMBJ & BouncyCastle ---
-keep class com.hierynomus.** { *; }
-dontwarn com.hierynomus.**
-dontwarn org.bouncycastle.**
-dontwarn net.engio.mbassy.**
-dontwarn org.slf4j.**
-dontwarn javax.security.**
-dontwarn java.beans.**

# --- Coroutines & Coil ---
-dontwarn java.lang.instrument.**
-dontwarn sun.misc.**
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
