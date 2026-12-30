# Keep libadb-android and Conscrypt classes for Wireless ADB TLS 1.3 pairing
-keep class io.github.muntashirakon.adb.** { *; }
-keep class org.conscrypt.** { *; }
-dontwarn org.conscrypt.**
-dontwarn io.github.muntashirakon.adb.**
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
