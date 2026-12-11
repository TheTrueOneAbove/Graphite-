// Copied from PojavLauncher (LGPL-3.0), commit b12ad04; see launcher/engine/NOTICE.md.
package com.oracle.dalvik;

public final class VMLauncher {
	private VMLauncher() {
	}
	public static native int launchJVM(String[] args);
}
