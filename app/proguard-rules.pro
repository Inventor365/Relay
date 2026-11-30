# Relay Release R8 / ProGuard Configuration

# Keep stack trace line info for actionable crash reports
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Dynamic runtime lookup for android.debug.IAdbManager$Stub transaction codes
-dontwarn android.debug.**

# Kotlin / Compose metadata safety
-dontwarn kotlin.jvm.functions.**

# Strip verbose and debug log statements in release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
