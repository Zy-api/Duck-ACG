-dontwarn org.jetbrains.annotations.**
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class okhttp3.** { *; }
-keep class okio.** { *; }
-keep class kotlinx.serialization.** { *; }
-keepclassmembers class kotlinx.serialization.json.** { *; }
-keep,includedescriptorclasses class com.example.resourcehub.data.**$$serializer { *; }
-keepclassmembers class com.example.resourcehub.data.** {
    *** Companion;
}
-keepclasseswithmembers class com.example.resourcehub.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.example.resourcehub.** { *; }
# BT 内核：JNI 类名/方法签名必须原样保留（防御性；当前 minify 未启用）
-keep class org.libtorrent4j.** { *; }
-dontwarn org.libtorrent4j.**

# =====【3.5.5】Sigmob WindAds SDK keep 规则（官方接入说明） =====
-keep class com.sigmob.sdk.** { *; }
-keep interface com.sigmob.sdk.** { *; }
-keep class com.sigmob.windad.** { *; }
-keep interface com.sigmob.windad.** { *; }
-keep class com.czhj.** { *; }
-keep interface com.czhj.** { *; }
-keep class com.tan.mark.** { *; }
# miitmdid（OAID 组件）
-dontwarn com.bun.**
-keep class com.bun.** { *; }
-keep class a.** { *; }
-keep class XI.CA.XI.** { *; }
-keep class XI.K0.XI.** { *; }
-keep class XI.XI.K0.** { *; }
-keep class XI.vs.K0.** { *; }
-keep class XI.xo.XI.XI.** { *; }
-keep class com.asus.msa.SupplementaryDID.** { *; }
-keep class com.asus.msa.sdid.** { *; }
-keep class com.huawei.hms.ads.identifier.** { *; }
-keep class com.samsung.android.deviceidservice.** { *; }
-keep class com.zui.opendeviceidlibrary.** { *; }
-dontwarn com.sigmob.**
