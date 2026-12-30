# ProGuard rules for StickerPort

# Keep native methods (critical for JNI bridge to libwebp)
-keepclasseswithmembernames class * {
    native <methods>;
}

# Keep Room database entities and DAOs (prevents runtime crashes)
-keep class pk.org.x.stickerport.data.local.** { *; }
-keep interface pk.org.x.stickerport.data.local.dao.** { *; }

# Keep Lottie animation classes
-dontwarn com.airbnb.lottie.**
-keep class com.airbnb.lottie.** { *; }

# Keep Glide image loading classes
-keep public class * implements com.bumptech.glide.module.GlideModule
-keep class * extends com.bumptech.glide.module.AppGlideModule { <init>(...); }
-keep public enum com.bumptech.glide.load.ImageHeaderParser$** {
    **[] $VALUES;
    public *;
}

# Keep ContentProvider for WhatsApp integration (critical for sticker export)
-keep class pk.org.x.stickerport.provider.StickerContentProvider { *; }

# Keep Telegram API models and parsers
-keep class pk.org.x.stickerport.data.network.model.** { *; }

# Keep conversion engine result types (used for pattern matching)
-keep class pk.org.x.stickerport.engine.StickerConversionResult { *; }
-keep class pk.org.x.stickerport.engine.StickerConversionResult$* { *; }

# Keep OkHttp platform classes
-dontwarn okhttp3.**
-dontwarn okio.**
-keepnames class okhttp3.internal.publicsuffix.PublicSuffixDatabase

# Keep Kotlin metadata for reflection
-keep class kotlin.Metadata { *; }

# Keep serialization classes
-keepattributes *Annotation*, InnerClasses
-keepattributes Signature, Exception

# Strip verbose/debug/info logging from release builds (keeps warnings and errors).
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# Keep line numbers for debugging stack traces
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
