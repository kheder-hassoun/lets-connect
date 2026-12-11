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
# Embedded NetBird (gomobile): the native library finds these classes and methods by name.
-keep class go.** { *; }
-keep class io.nbbridge.** { *; }
-dontwarn go.**
-dontwarn io.nbbridge.**

# Room generates its own code, but keep entities/DAOs readable for its reflection-free lookups.
-keep class pro.devapp.walkietalkiek.link.db.** { *; }
