# Keep KuGou JSON model parsing reflective access safe.
-keepattributes *Annotation*
-keep class com.whalebeat.tv.data.** { *; }
-keep class androidx.media3.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**

# Compose 动画核心包整体留住。之前 MV 页一开抽屉就
#   NoSuchMethodError: No virtual method at(Ljava/lang/Object;I)KeyframeEntity
# 根因是 material3 1.1.2 与 compose 1.6.0 不匹配（已把 material3 升到 1.2.0），
# 这条 keep 是顺手的保险，代价几十 KB。
-keep class androidx.compose.animation.core.** { *; }
-dontwarn androidx.compose.animation.core.**
