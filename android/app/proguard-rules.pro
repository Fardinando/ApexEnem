# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers @kotlinx.serialization.Serializable class ** { *** Companion; *; }
-keepclasseswithmembers class ** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.apexenem.android.**$$serializer { *; }
# hCaptcha usa WebView + JS bridge
-keep class com.hcaptcha.sdk.** { *; }
-keepclassmembers class * { @android.webkit.JavascriptInterface <methods>; }
# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Credential Manager (senhas salvas)
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** { *; }
