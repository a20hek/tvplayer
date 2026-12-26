package app.mpvnova.player;

import android.view.Surface;

import java.nio.charset.StandardCharsets;

@SuppressWarnings("unused")
public final class MPVLib {
    /** Hears from mpv, on mpv's own thread. Only one engine can run at a time. */
    public static volatile MpvEventObserver observer;

    static {
        System.loadLibrary("mpv");
        System.loadLibrary("player");
    }

    private MPVLib() {
    }

    public static void ensureLoaded() {
    }

    public static native void create();
    public static native void init();
    public static native void destroy();
    public static native void attachSurface(Surface surface);
    public static native void detachSurface();

    public static native int commandAsync(long requestId, String[] cmd);

    public static native int setOptionString(String name, String value);

    public static native String getPropertyString(String property);
    public static native void setPropertyString(String property, String value);

    public static native void observeProperty(String property, int format);

    public static void eventProperty(String property) {
        MpvEventObserver listener = observer;
        if (listener != null) listener.eventProperty(property);
    }

    public static void eventProperty(String property, long value) {
        MpvEventObserver listener = observer;
        if (listener != null) listener.eventProperty(property, value);
    }

    public static void eventProperty(String property, boolean value) {
        MpvEventObserver listener = observer;
        if (listener != null) listener.eventProperty(property, value);
    }

    public static void eventProperty(String property, String value) {
        MpvEventObserver listener = observer;
        if (listener != null) listener.eventProperty(property, value);
    }

    public static void eventProperty(String property, double value) {
        MpvEventObserver listener = observer;
        if (listener != null) listener.eventProperty(property, value);
    }

    public static void event(int eventId) {
        MpvEventObserver listener = observer;
        if (listener != null) listener.event(eventId);
    }

    public static String stringFromUtf8(byte[] value) {
        return new String(value, StandardCharsets.UTF_8);
    }

    public static byte[] bytesFromString(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }
}
