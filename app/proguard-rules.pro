# R8 / ProGuard rules for Aklaty release builds (SEC-04 & PERF-03)

# Keep Room entities, DAOs, and generated database implementations
-keep class com.example.data.model.** { *; }
-keep class com.example.data.local.AklatyDatabase_Impl { *; }
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**

# OkHttp optional platform warnings
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Preserve clean crash line numbers without revealing local source paths
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
