# Keep KuGou JSON model parsing reflective access safe.
-keepattributes *Annotation*
-keep class com.whalebeat.tv.data.** { *; }
-keep class androidx.media3.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
