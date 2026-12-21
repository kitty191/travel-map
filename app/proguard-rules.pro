# Keep AMap SDK & Kotlinx Serialization models intact
-keep class com.amap.api.** { *; }
-keep class com.autonavi.** { *; }
-keepattributes *Annotation*, InnerClasses
-dontwarn com.amap.api.**
-dontwarn com.autonavi.**
