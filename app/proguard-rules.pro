# Keep app models, Room entities/DAOs, and kotlinx.serialization generated classes
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keep class com.bdixstream.app.data.model.** { *; }
-keep class com.bdixstream.app.data.local.** { *; }
-keep class com.bdixstream.app.data.remote.DirectLinkSource { *; }
-keep class com.bdixstream.app.data.remote.DirectoryEntry { *; }

# Keep kotlinx.serialization serializers & companion factories
-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}
-keepclassmembers class com.bdixstream.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.bdixstream.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# CRITICAL: Keep native JNI bindings for 16 KB FFmpeg audio decoder (libffmpegJNI.so)
-keep class androidx.media3.decoder.ffmpeg.** { *; }
-keepclassmembers class androidx.media3.decoder.ffmpeg.** {
    native <methods>;
    <init>(...);
}

# Keep Media3 renderers, extractors, and custom audio/text processors
-keep class com.bdixstream.app.player.** { *; }
-keep class androidx.media3.exoplayer.** { *; }
-keep class androidx.media3.extractor.** { *; }
-keep class androidx.media3.datasource.** { *; }

# Keep Apache Commons Net FTP & Jsoup reflection-touched classes
-keep class org.apache.commons.net.ftp.** { *; }
-dontwarn org.apache.commons.net.**
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**
-dontwarn sun.misc.**
-dontwarn java.lang.invoke.**
