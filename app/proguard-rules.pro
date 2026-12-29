# Keep Rust JNI bridge methods
-keep class com.lantern.sms.nativebridge.LanternNative { *; }

# Keep SQLCipher native classes
-keep class net.zetetic.database.** { *; }
-keep class net.sqlcipher.** { *; }

# Keep Room generated database & entities
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-keepattributes Signature, InnerClasses, EnclosingMethod

# Haze backdrop blur & Coil 3 image loader
-keep class dev.chrisbanes.haze.** { *; }
-dontwarn dev.chrisbanes.haze.**
-keep class coil3.** { *; }
-dontwarn coil3.**
