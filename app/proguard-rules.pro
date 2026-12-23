# Keep AMap SDK & Kotlinx Serialization models intact
-keep class com.amap.api.** { *; }
-keep class com.autonavi.** { *; }
-keepattributes *Annotation*, InnerClasses, Signature
-dontwarn com.amap.api.**
-dontwarn com.autonavi.**

# Kotlinx Serialization
-keepattributes RuntimeVisibleAnnotations, AnnotationDefault
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.tripmap.app.model.**$$serializer { *; }
-keep,includedescriptorclasses class com.tripmap.app.data.**$$serializer { *; }
-keepclassmembers class com.tripmap.app.model.** {
    *** Companion;
}
-keepclassmembers class com.tripmap.app.data.** {
    *** Companion;
}
-keepclassmembers enum com.tripmap.app.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
