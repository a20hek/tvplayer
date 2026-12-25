# Release builds log nothing: a message could name a file or say what was searched for.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
    public static int println(...);
}

# Native callbacks are reached through JNI rather than Java references.
-keep class app.mpvnova.player.MPVLib {
    *;
}
