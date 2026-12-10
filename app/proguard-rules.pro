# Shrink only: the packed HyperClipFix dex and the in-memory glass dex link to classes by name.
-dontobfuscate
-dontoptimize
-keep class io.github.leekin2.xgboard.** { *; }
-keep class dev.jason.gboardpatches.** { *; }
-keep class org.lsposed.hiddenapibypass.** { *; }
-keep class io.github.libxposed.** { *; }
-keep class kotlin.** { *; }
-dontwarn **
