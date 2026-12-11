-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class app.ember.launcher.** { *** Companion; }
-keepclasseswithmembers class app.ember.launcher.** { kotlinx.serialization.KSerializer serializer(...); }

# OkHttp probes optional TLS providers reflectively; they are absent on Android and that is fine.
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**

# The native bridge (libpojavexec.so) binds to these classes and methods by name from C.
-keep class net.kdt.pojavlaunch.** { *; }
-keep class com.oracle.dalvik.** { *; }
-keep class org.lwjgl.glfw.CallbackBridge { *; }
-keepclasseswithmembernames class * { native <methods>; }
-keep class app.ember.launcher.engine.GameExit { *; }
