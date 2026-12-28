# Keep JNI bridge class and native method names intact so libbemyears_jni.so resolves them
-keep class eg.bemyears.engine.NativeTinyAsr {
    native <methods>;
    *;
}

# Keep foreground service components declared in AndroidManifest.xml
-keep class eg.bemyears.service.LiveCaptionService { *; }
-keep class eg.bemyears.service.OverlayCaptionService { *; }
-keep class eg.bemyears.MainActivity { *; }
