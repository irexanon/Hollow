# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.

# Keep class/method names readable for stack traces and Xposed reflection
-dontobfuscate
-keepattributes SourceFile,LineNumberTable,Signature,InnerClasses,EnclosingMethod,*Annotation*

# Keep LSPosed / Xposed Hook entry points & bridge classes (prevent R8 inlining / dead-code stripping)
-dontwarn de.robv.android.xposed.**
-keep class de.robv.android.xposed.** { *; }
-keep class com.hollow.app.isolation.hook.** { *; }
-keepclassmembers class com.hollow.app.isolation.hook.IsoVaultHookBridge {
    public static boolean isHookActive();
    public static int getHookVersion();
    public static long getHeartbeatTimestamp();
    *;
}
-keepclassmembers class com.hollow.app.MainActivity {
    public static boolean isLsposedModuleActiveReal();
}
-keepclassmembers class com.hollow.app.MainActivity$Companion {
    public boolean isLsposedModuleActiveReal();
}

# Keep isolation model classes & enums referenced by LSPosed hooks
-keep class com.hollow.app.isolation.model.** { *; }

# Keep Room entities & database classes
-keep class com.hollow.app.isolation.data.entity.** { *; }
-keep class * extends androidx.room.RoomDatabase { *; }
