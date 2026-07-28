#-------------------------------------------------
# 1. Project Specific
#-------------------------------------------------
# Preserve data models for Gson mapping
-keep class com.gamevoiverse.hitboxsmash.model.** { *; }
-keep class com.gamevoiverse.hitboxsmash.helper.model.** { *; }
-keep class com.gamevoiverse.hitboxsmash.helper.monetize.** { *; }

# Preserve Javascript interfaces and Annotations
-keepattributes *Annotation*,InnerClasses,EnclosingMethod,Signature,Exceptions
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

#-------------------------------------------------
# 2. Gson & Retrofit & OkHttp
#-------------------------------------------------
# Gson
-keep class com.google.gson.** { *; }
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken
-keep class sun.misc.Unsafe { *; }
-keep class com.google.gson.stream.** { *; }
-keep class com.google.gson.internal.** { *; }
-keep class com.google.gson.internal.bind.** { *; }
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# Retrofit
-keep class retrofit2.** { *; }
-dontwarn retrofit2.**
-keepclasseswithmembers class * {
    @retrofit2.http.* <methods>;
}

# OkHttp
-keep class okhttp3.** { *; }
-keep class okio.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-keepnames class okhttp3.internal.publicsuffix.PublicSuffixDatabase

#-------------------------------------------------
# 3. Firebase & Google Play Services & Credentials
#-------------------------------------------------
-keep class com.google.firebase.** { *; }
-dontwarn com.google.firebase.**
-keep class com.google.android.gms.** { *; }
-dontwarn com.google.android.gms.**
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }

# Firebase Messaging
-keep class com.google.firebase.messaging.** { *; }

#-------------------------------------------------
# 4. Ads Networks (Mediation & SDKs)
#-------------------------------------------------
# Google Mobile Ads
-keep class com.google.android.gms.ads.** { *; }
-keep class com.google.ads.mediation.** { *; }

# Unity Ads
-keep class com.unity3d.services.** { *; }
-keep class com.unity3d.ads.** { *; }
-dontwarn com.unity3d.services.**
-dontwarn com.unity3d.ads.**

# Facebook / Meta Audience Network
-keep class com.facebook.ads.** { *; }
-dontwarn com.facebook.ads.**

# InMobi
-keep class com.inmobi.** { *; }
-dontwarn com.inmobi.**
-keep public class com.inmobi.ads.InMobi* { public *; }
-keep class com.inmobi.commons.core.configs.Config { *; }
-keep class com.squareup.picasso.** { *; }
-dontwarn com.squareup.picasso.**

# Vungle
-keep class com.vungle.warren.** { *; }
-dontwarn com.vungle.warren.**
-keep class com.vungle.ads.** { *; }
-dontwarn com.vungle.ads.**

# Pangle (PAG SDK)
-keep class com.bytedance.sdk.openadsdk.** { *; }
-dontwarn com.bytedance.sdk.openadsdk.**
-keep class com.bytedance.sdk.component.** { *; }
-dontwarn com.bytedance.sdk.component.**
-keep class com.pangle.global.** { *; }
-dontwarn com.pangle.**
-dontwarn com.bytedance.**
-keep class com.bytedance.pangle.** { *; }
-keep class com.bytedance.sdk.** { *; }
-keep class com.bytedance.android.** { *; }
-keep class ms.bd.c.** { *; }
-keep class com.pgl.sys.ces.** { *; }

# Fyber FairBid
-keep class com.fyber.** { *; }
-dontwarn com.fyber.**

# CloudX SDK
-keep class io.cloudx.** { *; }
-dontwarn io.cloudx.**

#-------------------------------------------------
# 5. OneSignal
#-------------------------------------------------
-keep class com.onesignal.** { *; }
-dontwarn com.onesignal.**
-keep class com.onesignal.notifications.internal.receiver.NotificationDismissReceiver { *; }
-keep class com.onesignal.notifications.internal.receiver.NotificationOpenedReceiver { *; }

#-------------------------------------------------
# 6. Core Jetpack & Security
#-------------------------------------------------
-keep class androidx.lifecycle.** { *; }
-keep class androidx.security.** { *; }
-keep class androidx.multidex.** { *; }
-keep class androidx.fragment.app.** { *; }
-keep class androidx.appcompat.widget.** { *; }

# Android Security Crypto
-dontwarn androidx.security.crypto.**
-keep class androidx.security.crypto.** { *; }

#-------------------------------------------------
# 7. Kotlin & Coroutines
#-------------------------------------------------
-keep class kotlinx.coroutines.** { *; }
-keep class kotlin.reflect.jvm.internal.** { *; }
-keep class kotlin.Metadata { *; }
-dontwarn kotlinx.coroutines.**

#-------------------------------------------------
# 8. Misc & Performance
#-------------------------------------------------
# Preserve Line Numbers for Crashlytics
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Remove debug logs in release build (Optional, but recommended)
#-assumenosideeffects class android.util.Log {
#    public static *** d(...);
#    public static *** v(...);
#    public static *** i(...);
#    public static *** w(...);
#}