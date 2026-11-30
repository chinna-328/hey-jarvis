# Google Gen AI SDK: model classes are (de)serialized by Jackson via AutoValue builders and
# annotations; it ships no shrinker rules, so keep its classes and the metadata Jackson reads.
-keep class com.google.genai.** { *; }
-keepattributes RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,AnnotationDefault,Signature,InnerClasses,EnclosingMethod,Exceptions
-keepclassmembers class * {
    @com.fasterxml.jackson.annotation.* *;
}
-keep class com.fasterxml.jackson.databind.ext.** { *; }
-keep class com.fasterxml.jackson.datatype.** { *; }
-keep class com.fasterxml.jackson.module.kotlin.** { *; }

# Optional JVM-only dependencies referenced by the SDKs' HTTP/auth stacks but unused on Android.
-dontwarn javax.annotation.**
-dontwarn org.slf4j.**
-dontwarn org.apache.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn com.google.j2objc.annotations.**
-dontwarn java.beans.**
-dontwarn javax.naming.**
-dontwarn org.ietf.jgss.**
-dontwarn com.google.api.client.http.apache.**

# ONNX Runtime: classes are created and called from native code (JNI).
-keep class ai.onnxruntime.** { *; }

# Vosk (custom wake phrase) talks to native code through JNA, which uses reflection.
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep class org.vosk.** { *; }
-dontwarn java.awt.**

# LiteRT-LM (offline model): its Kotlin classes are created and called from native code (JNI)
# and it ships no shrinker rules.
-keep class com.google.ai.edge.litertlm.** { *; }
