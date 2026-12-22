# youtubedl-android (yt-dlp, FFmpeg, aria2c, common + commons-compress zip extraction via reflection)
-keep class com.yausername.** { *; }
-keep class org.apache.commons.** { *; }
-dontwarn org.tukaani.xz.**
-keep class com.fasterxml.jackson.** { *; }

# NewPipeExtractor + Rhino + Protobuf + Jsoup + Nanojson
-keep class org.schabi.newpipe.extractor.** { *; }
-keep class org.mozilla.javascript.** { *; }
-keep class com.grack.nanojson.** { *; }
-keep class com.google.protobuf.** { *; }
-keep class org.jsoup.** { *; }
-dontwarn org.mozilla.javascript.**
-dontwarn javax.lang.model.**
-dontwarn java.lang.management.**
-dontwarn org.slf4j.**
-dontwarn com.fasterxml.jackson.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.linkdrop.app.**$$serializer { *; }
-keepclassmembers class com.linkdrop.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.linkdrop.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Room entities
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-keepclassmembers class * {
    @androidx.room.PrimaryKey *;
}

# OkHttp
-dontwarn okhttp3.**
-keepattributes Signature
-keep class okhttp3.** { *; }

# Coil 3
-keep class coil3.** { *; }
-dontwarn coil3.PlatformContext
-dontwarn org.jspecify.annotations.**
-dontwarn javax.script.**
