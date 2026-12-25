# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.SerializationKt
-keep,includedescriptorclasses class dev.githubyou.**$$serializer { *; }
-keepclassmembers class dev.githubyou.** {
    *** Companion;
}
-keepclasseswithmembers class dev.githubyou.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Ktor / OkHttp / Coroutines
-dontwarn io.ktor.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.slf4j.**
-keepclassmembers class * implements android.content.BroadcastReceiver {
    public <init>(...);
}
-keep class dev.githubyou.app.notifications.NotificationSyncWorker { *; }
-keep class dev.githubyou.app.notifications.NotificationActionReceiver { *; }
