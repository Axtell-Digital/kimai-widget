# kotlinx.serialization: keep generated serializers for our models.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class dev.axtell.kimaiwidget.** {
    *** Companion;
}
-keepclasseswithmembers class dev.axtell.kimaiwidget.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class dev.axtell.kimaiwidget.**$$serializer { *; }

# Glance action callbacks are instantiated by class name.
-keep class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }

# OkHttp optional platform classes.
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
