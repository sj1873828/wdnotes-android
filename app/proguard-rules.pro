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
-keepattributes SourceFile,LineNumberTable

# Room Database rules
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**

# Data models and entities preservation for R8
-keepclassmembers class com.example.model.** { *; }
-keep class com.example.model.** { *; }
-keepclassmembers class com.example.data.** { *; }
-keep class com.example.data.** { *; }

# OkHttp & Okio optimization rules
-dontwarn okhttp3.**
-dontwarn okio.**


# Interfaz JavaScript del WebView de vista previa HTML
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
