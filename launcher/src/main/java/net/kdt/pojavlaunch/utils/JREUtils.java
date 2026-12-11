package net.kdt.pojavlaunch.utils;

import android.content.Context;

/**
 * Names and signatures are dictated by libpojavexec.so (JNI symbols are derived from this class name), so this class
 * only declares the natives. The logic that uses them lives in app.ember.launcher.engine.
 */
public final class JREUtils {
    private JREUtils() {}

    public static native int chdir(String path);
    public static native boolean dlopen(String libPath);
    public static native void setLdLibraryPath(String ldLibraryPath);
    public static native void setupBridgeWindow(Object surface);
    public static native void releaseBridgeWindow();
    public static native void initializeHooks();
    public static native void setupExitMethod(Context context);

    static {
        System.loadLibrary("exithook");
        System.loadLibrary("pojavexec");
    }
}
