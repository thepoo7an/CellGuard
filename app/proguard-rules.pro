# CellGuard ProGuard / R8 Rules
-keepattributes Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable

# Room Database & Entities
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-dontwarn androidx.room.paging.**

# OkHttp & Kotlin Coroutines
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Reflection fallback for WifiManager.isWifiApEnabled (safe rootless hotspot check)
-keepclassmembers class android.net.wifi.WifiManager {
    public boolean isWifiApEnabled();
}
