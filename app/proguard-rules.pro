-keep class com.lantern.sms.nativebridge.LanternNative { *; }

-keep class net.zetetic.database.** { *; }
-keep class net.sqlcipher.** { *; }

-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

-dontwarn okhttp3.**
-dontwarn okio.**
-keepattributes Signature, InnerClasses, EnclosingMethod

-keep class dev.chrisbanes.haze.** { *; }
-dontwarn dev.chrisbanes.haze.**
-keep class coil3.** { *; }
-dontwarn coil3.**
