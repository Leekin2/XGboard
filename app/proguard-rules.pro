# Shrink only: the packed HyperClipFix dex and the in-memory glass dex link to classes by name.
-dontobfuscate
-dontoptimize
-keep class io.github.leekin2.xgboard.** { *; }
# Classic-Xposed stand-in used by the packed Kashi bar dex.
-keep class de.robv.android.xposed.** { *; }
-keep class dev.jason.gboardpatches.** { *; }
-keep class org.lsposed.hiddenapibypass.** { *; }
-keep class org.luckypray.dexkit.** { *; }
-keep class com.google.flatbuffers.** { *; }
-keep class io.github.libxposed.** { *; }
-keep class kotlin.** { *; }
-dontwarn **
