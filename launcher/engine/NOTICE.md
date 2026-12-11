# Game engine bridge — origin and licence

The files in `engine/jni/` are the native bridge from **PojavLauncher**
(https://github.com/PojavLauncherTeam/PojavLauncher), commit `b12ad048157b3aa255d078c235dd4571e1900309`,
licensed under the **GNU Lesser General Public License v3.0** (see `LICENSE.LGPL-3.0`).

They are used as a separate shared library (`libpojavexec.so`, `libexithook.so`, `liblinkerhook.so`) that the app loads at
run time, so you can replace them with your own build of these sources.

Changes from upstream:
- `Android.mk`: the AWT modules (`pojavexec_awt`, `awt_xawt`, `awt_headless`) were removed; Minecraft does not need them.
- `awt_bridge.c` and `awt_xawt/` were removed for the same reason.
- `Application.mk`: links with `-z max-page-size=16384` so the libraries load on 16 KB-page devices.
- The Java classes in `src/main/java` (`org.lwjgl.glfw.CallbackBridge`, `net.kdt.pojavlaunch.Logger`, `...utils.JREUtils`,
  `com.oracle.dalvik.VMLauncher`) are adapted from PojavLauncher because the native code binds to those exact names.
  `@CriticalNative` and `CriticalNativeTest` were dropped, so the library uses ordinary JNI calls; `Logger` loads the
  library in a static block; `ExitActivity` only forwards to the launcher's own exit screen.

`engine/fetch-binaries.sh` downloads the prebuilt LWJGL / GL4ES / OpenAL / FreeType libraries and the LWJGL+GLFW classes
jar from the same Pojav commit into `engine/vendor/` (not committed). Their upstream licences apply: LWJGL (BSD-3-Clause),
GL4ES (MIT), OpenAL Soft (LGPL-2.0+), FreeType (FreeType License), JNA (LGPL-2.1 or Apache-2.0).

The Java runtime itself (OpenJDK, GPLv2 with Classpath Exception) is not bundled; the app installs it on the device.
