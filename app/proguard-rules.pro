# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Preserve readable line numbers and source file names for ANR / Crash diagnostics
-keepattributes SourceFile,LineNumberTable
-keepattributes Signature,InnerClasses,EnclosingMethod,AnnotationDefault,*Annotation*

# ONNX Runtime native bridge & JNI callbacks
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**

# Room entities, DAOs, and generated database classes
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao class * { *; }
-keep class com.example.data.local.** { *; }

# DataStore Preferences & Protobuf reflection helpers
-keepclassmembers class * extends androidx.datastore.preferences.protobuf.GeneratedMessageLite {
    <fields>;
}
-keep class androidx.datastore.preferences.** { *; }
-dontwarn androidx.datastore.**

# Jetpack Compose runtime / animation / UI stability helpers
-keep class androidx.compose.runtime.** { *; }
-dontwarn androidx.compose.**

# Voice, SpeechRecognizer, TextToSpeech, and verification stack
-keep class com.example.voice.** { *; }
-keep class android.speech.** { *; }

# BuildConfig, models, diagnostics, and network update manifest
-keep class com.example.BuildConfig { *; }
-keep class com.example.model.** { *; }
-keep class com.example.diagnostics.** { *; }
-keep class com.example.data.network.RemoteVersionManifest { *; }
-keep class com.example.data.network.UpdateCheckResult { *; }
-keep class com.example.data.network.UpdateCheckResult$* { *; }

# AndroidManifest entry points (Application, Activity, Services)
-keep public class com.example.JarvisApplication { *; }
-keep public class com.example.MainActivity { *; }
-keep public class com.example.vision.ScreenCaptureService { *; }
-keep public class com.example.voice.LiveVoiceService { *; }
-keep public class com.example.overlay.FloatingOrbOverlayService { *; }
-keep public class com.example.phone.JarvisLockAccessibilityService { *; }

# OkHttp / Okio optional TLS provider warnings
-keepattributes Signature
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**


