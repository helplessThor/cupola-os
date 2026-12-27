# Cupola OS R8 Full Mode Rules

# Keep manifest components
-keep public class com.cupolaos.launcher.ui.HomeActivity
-keep public class com.cupolaos.launcher.ui.SettingsActivity
-keep public class com.cupolaos.launcher.media.MediaAccessService
-keep public class com.cupolaos.launcher.telemetry.TripTrackingService
-keep public class com.cupolaos.launcher.system.ProjectionHandoverReceiver

# Strip debug/verbose/info logs in release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# Remove Kotlin debug metadata & Intrinsics null-check strings for ultra-small APK
-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
    public static void checkNotNullParameter(java.lang.Object, java.lang.String);
    public static void checkNotNullExpressionValue(java.lang.Object, java.lang.String);
    public static void checkParameterIsNotNull(java.lang.Object, java.lang.String);
}
