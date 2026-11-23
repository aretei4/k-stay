# Room / Hilt generate code that is already kept by their own consumer rules.
-keepclassmembers class * extends androidx.room.RoomDatabase { <init>(); }
-keep class com.khaga.mobile.kstay.data.local.entity.** { *; }
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
