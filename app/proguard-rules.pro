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

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

# --- Moshi (JSON model classes used for the legacy-import feature) ---
# Standard rules from https://github.com/square/moshi - keeps annotation-driven
# adapter lookup and generated *JsonAdapter classes working under R8.
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keep @com.squareup.moshi.JsonQualifier interface *
-keepnames @com.squareup.moshi.JsonClass class *
-if @com.squareup.moshi.JsonClass class *
-keep class <1>JsonAdapter {
    <init>(...);
    <fields>;
}
-if @com.squareup.moshi.JsonClass class * extends java.lang.Enum
-keepclassmembers class <1> {
    <fields>;
}
-keepclassmembers @com.squareup.moshi.JsonClass class * {
    synthetic <methods>;
}
-keep @interface com.squareup.moshi.Json

# Data models are (de)serialized by both codegen and the reflective Moshi
# fallback used for legacy JSON import - keep them whole rather than trying
# to enumerate exactly which members reflection touches.
-keep class com.example.myapplication.data.model.** { *; }
-keepclassmembers class com.example.myapplication.data.model.** { *; }
-keep class kotlin.Metadata { *; }