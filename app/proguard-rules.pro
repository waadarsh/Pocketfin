# Add project specific ProGuard rules here.
# By default, the flags in this file are appended to flags specified
# in android-sdk/tools/proguard/proguard-android.txt
# You can edit the include path and order by changing the proguardFiles
# directive in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

-dontobfuscate
#-renamesourcefileattribute SourceFile
#-keepattributes SourceFile,LineNumberTable

# Release builds shrink but do not optimise, as before the move to AGP 9
-dontoptimize

# Started by the FFmpeg launcher with app_process, so nothing in the app refers to it
-keep class dev.waadarsh.pocketfin.VideoPipe { public static void main(java.lang.String[]); }
