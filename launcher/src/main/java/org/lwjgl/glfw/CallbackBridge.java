package org.lwjgl.glfw;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;


import java.util.ArrayList;

/**
 * Android-side half of the input bridge. libpojavexec.so binds to this exact class name (a second class with the same name
 * lives inside the game's JVM, in lwjgl-glfw-classes.jar). Adapted from PojavLauncher (LGPL-3.0); see launcher/engine/NOTICE.md.
 * Gamepad buffers and AWT are not wired up yet.
 */
public final class CallbackBridge {
    private CallbackBridge() {}

    public interface GrabListener { void onGrabState(boolean grabbing); }

    public static final int CLIPBOARD_COPY = 2000;
    public static final int CLIPBOARD_PASTE = 2001;
    public static final int CLIPBOARD_OPEN = 2002;

    /** Set by the game activity before the JVM starts; the clipboard bridge needs a Context. */
    public static volatile Context appContext;

    public static volatile int windowWidth, windowHeight;
    public static volatile int physicalWidth, physicalHeight;
    public static float mouseX, mouseY;
    public static volatile boolean holdingAlt, holdingCapslock, holdingCtrl, holdingNumlock, holdingShift;

    /** The JVM's GLFW thread calls into this class and has no Looper, so everything that needs one goes through this. */
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static volatile boolean isGrabbing = false;
    private static final ArrayList<GrabListener> grabListeners = new ArrayList<>();

    // GLFW modifier bits
    public static final int MOD_SHIFT = 0x1, MOD_CONTROL = 0x2, MOD_ALT = 0x4, MOD_CAPS_LOCK = 0x10, MOD_NUM_LOCK = 0x20;

    public static int getCurrentMods() {
        int m = 0;
        if (holdingShift) m |= MOD_SHIFT;
        if (holdingCtrl) m |= MOD_CONTROL;
        if (holdingAlt) m |= MOD_ALT;
        if (holdingCapslock) m |= MOD_CAPS_LOCK;
        if (holdingNumlock) m |= MOD_NUM_LOCK;
        return m;
    }

    public static void sendCursorPos(float x, float y) {
        mouseX = x;
        mouseY = y;
        nativeSendCursorPos(x, y);
    }

    public static void sendKeycode(int keycode, char keychar, int scancode, int modifiers, boolean isDown) {
        if (keycode != 0) nativeSendKey(keycode, scancode, isDown ? 1 : 0, modifiers);
        if (isDown && keychar != '\u0000') {
            nativeSendCharMods(keychar, modifiers);
            nativeSendChar(keychar);
        }
    }

    public static void sendChar(char keychar, int modifiers) {
        nativeSendCharMods(keychar, modifiers);
        nativeSendChar(keychar);
    }

    public static void sendKey(int glfwKey, boolean down) {
        sendKeycode(glfwKey, '\u0000', 0, getCurrentMods(), down);
    }

    public static void sendMouseButton(int button, boolean down) {
        nativeSendMouseButton(button, down ? 1 : 0, getCurrentMods());
    }

    public static void sendScroll(double xoffset, double yoffset) {
        nativeSendScroll(xoffset, yoffset);
    }

    public static void sendUpdateWindowSize(int w, int h) {
        nativeSendScreenSize(w, h);
    }

    public static boolean isGrabbing() { return isGrabbing; }

    public static void addGrabListener(GrabListener l) {
        synchronized (grabListeners) {
            l.onGrabState(isGrabbing);
            grabListeners.add(l);
        }
    }

    public static void removeGrabListener(GrabListener l) {
        synchronized (grabListeners) { grabListeners.remove(l); }
    }

    // ---- called from the JVM side through JNI (names and signatures are fixed by libpojavexec.so)

    @SuppressWarnings("unused")
    public static String accessAndroidClipboard(int type, String copy) {
        Context ctx = appContext;
        if (ctx == null) return null;
        ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
        switch (type) {
            case CLIPBOARD_COPY:
                cm.setPrimaryClip(ClipData.newPlainText("Copy", copy));
                return null;
            case CLIPBOARD_PASTE:
                if (cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) {
                    CharSequence t = cm.getPrimaryClip().getItemAt(0).getText();
                    return t == null ? "" : t.toString();
                }
                return "";
            default:
                return null; // CLIPBOARD_OPEN (open a link) is not supported yet
        }
    }

    @SuppressWarnings("unused")
    private static void onDirectInputEnable() { /* gamepad direct input: not wired up yet */ }

    @SuppressWarnings("unused")
    private static void onGrabStateChanged(final boolean grabbing) {
        isGrabbing = grabbing;
        // Called from the game's thread. Debounce one frame like upstream: the game flips grab twice when it closes a screen.
        MAIN.postDelayed(() -> {
            if (isGrabbing != grabbing) return;
            synchronized (grabListeners) {
                for (GrabListener g : new ArrayList<>(grabListeners)) g.onGrabState(grabbing);
            }
        }, 16);
    }

    // ---- natives (registered by libpojavexec.so; with no CriticalNativeTest class it picks the plain JNI convention)

    public static native void nativeSetUseInputStackQueue(boolean useInputStackQueue);
    private static native boolean nativeSendChar(char codepoint);
    private static native boolean nativeSendCharMods(char codepoint, int mods);
    private static native void nativeSendKey(int key, int scancode, int action, int mods);
    private static native void nativeSendCursorPos(float x, float y);
    private static native void nativeSendMouseButton(int button, int action, int mods);
    private static native void nativeSendScroll(double xoffset, double yoffset);
    private static native void nativeSendScreenSize(int width, int height);
    public static native void nativeSetWindowAttrib(int attrib, int value);

    static {
        System.loadLibrary("pojavexec");
    }
}
