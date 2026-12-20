# Minification is disabled for release in v1; these rules exist so enabling it
# later does not silently strip Room/Compose internals.
-keep class com.spendlens.app.data.db.** { *; }
-keepclassmembers class * extends androidx.room.RoomDatabase { <init>(); }
-dontwarn org.jetbrains.annotations.**
