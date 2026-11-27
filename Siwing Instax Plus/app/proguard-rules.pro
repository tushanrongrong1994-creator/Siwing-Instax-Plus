# Keep CameraX and Camera2Interop classes safe under R8 minification
-keep class androidx.camera.camera2.** { *; }
-keep class androidx.camera.core.** { *; }
-keep class androidx.camera.lifecycle.** { *; }
-keep class androidx.camera.view.** { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep <methods>;
}
