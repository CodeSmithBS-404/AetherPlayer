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

# --- Coil 3 ---
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
