# Navigation type-safe routes, kotlinx.serialization, Hilt and Room ship their own consumer rules.
# Strip verbose/debug logging from release builds.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
