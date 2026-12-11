package net.kdt.pojavlaunch;

import android.content.Context;

import app.ember.launcher.engine.GameExit;

/**
 * libpojavexec.so calls this class by name when the game exits with an error (see stdio_is.c). It only forwards to
 * {@link GameExit}, which opens the screen that explains what happened.
 */
public final class ExitActivity {
    private ExitActivity() {}

    @SuppressWarnings("unused")
    public static void showExitMessage(Context context, int code, boolean isSignal) {
        GameExit.show(context, code, isSignal, null);
    }
}
