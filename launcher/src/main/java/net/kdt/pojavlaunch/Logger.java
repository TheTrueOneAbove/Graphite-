// Copied from PojavLauncher (LGPL-3.0), commit b12ad04; see launcher/engine/NOTICE.md.
package net.kdt.pojavlaunch;

/** Singleton class made to log on one file
 * The singleton part can be removed but will require more implementation from the end-dev
 */

public class Logger {
    static {
        // The natives live in libpojavexec.so; make sure it is loaded no matter which class is touched first.
        System.loadLibrary("pojavexec");
    }

    /** Print the text to the log file if not censored */
    public static native void appendToLog(String text);

    /** Reset the log file, effectively erasing any previous logs */
    public static native void begin(String logFilePath);

    /** Small listener for anything listening to the log */

    public interface eventLogListener {
        void onEventLogged(String text);
    }

    /** Link a log listener to the logger */
    public static native void setLogListener(eventLogListener logListener);
}
