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
