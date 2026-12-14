# CellGuard R8 rules
#
# AndroidX, Compose, Room, OkHttp, and coroutines publish their own consumer rules. Keep this file
# limited to reflection and persistence contracts owned by CellGuard so R8 can optimize the rest.

# Preserve metadata needed by Room and useful for deobfuscating production stack traces.
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeInvisibleAnnotations,AnnotationDefault,SourceFile,LineNumberTable

# Room resolves the generated database implementation from the database class name.
-keep class * extends androidx.room.RoomDatabase

# These enum names are persisted in Room/DataStore and read back with Enum.valueOf(String).
-keepclassmembers,allowoptimization enum io.github.thepoo7an.cellguard.domain.model.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    public static ** *;
}

# Optional TLS providers referenced by OkHttp are not bundled with the app.
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**

# HotspotMonitor reflects on android.net.wifi.WifiManager.isWifiApEnabled. Framework classes are
# outside R8's program input, so no app keep rule is required for that hidden platform method.
