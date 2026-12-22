-keepattributes *Annotation*,Signature
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn kotlin.**
-keep class com.axiotune.app.model.** { *; }
-assumenosideeffects class android.util.Log {
    public static int d(...);
    public static int v(...);
}
