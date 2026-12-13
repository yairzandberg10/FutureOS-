# The framework calls these through binder/reflection from classes R8 cannot see (compileOnly stubs).
-keep class com.future.systemui.** { *; }
-dontwarn com.android.internal.**
-dontwarn android.hardware.biometrics.**
-dontwarn android.hardware.fingerprint.**
-dontwarn android.app.ITransientNotificationCallback

# Security: debug/verbose logs never ship in release builds (logcat is readable
# over adb and by crash reporters; several call sites log numbers, paths and text).
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
