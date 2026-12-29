# Keep Media3 / ExoPlayer classes referenced reflectively
-dontwarn androidx.media3.**
-keep class androidx.media3.exoplayer.** { *; }
-keep class androidx.media3.ui.** { *; }

# Keep Kotlin coroutines metadata
-keepattributes Signature, InnerClasses, EnclosingMethod
-dontwarn kotlinx.coroutines.**
