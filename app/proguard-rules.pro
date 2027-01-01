# Release builds drop verbose, debug and info logging. Warnings and errors stay, and never say what someone reads.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
