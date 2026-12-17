# Kokua release (R8 full mode) keep rules.

-keepattributes *Annotation*, InnerClasses, Signature, Exceptions, EnclosingMethod

# kotlinx.serialization: keep generated serializers + companions for our @Serializable classes.
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.alishahabi.kokua.**$$serializer { *; }
-keepclassmembers class com.alishahabi.kokua.** { *** Companion; }
-keepclasseswithmembers class com.alishahabi.kokua.** { kotlinx.serialization.KSerializer serializer(...); }
-keep class com.alishahabi.kokua.data.ModelInfo { *; }

# WorkManager instantiates our CoroutineWorkers reflectively.
-keep class com.alishahabi.kokua.work.** extends androidx.work.ListenableWorker { <init>(...); }

# Room generated implementations and entities.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep @androidx.room.Entity class * { *; }

# OkHttp / Okio (R8 full mode friendly).
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**
