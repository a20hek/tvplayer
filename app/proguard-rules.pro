# AppCompat instantiates this class by its name in the theme.
-keep class app.mpvnova.player.ShadowTextViewInflater {
    public <init>();
}

# RecyclerView instantiates this LayoutManager by name from XML layouts.
-keep class app.mpvnova.player.TvWeightedLinearLayoutManager {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet, int, int);
}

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
