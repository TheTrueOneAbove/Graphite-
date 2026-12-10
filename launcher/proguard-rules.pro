-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class app.ember.launcher.** { *** Companion; }
-keepclasseswithmembers class app.ember.launcher.** { kotlinx.serialization.KSerializer serializer(...); }

# OkHttp probes optional TLS providers reflectively; they are absent on Android and that is fine.
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
