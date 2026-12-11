package app.ember.launcher.core.engine

import kotlinx.serialization.Serializable
import java.io.File

/**
 * Everything the game process needs, handed over from the launcher process through a private file that the game process
 * deletes as soon as it has read it. Holds the access token (inside [gameArgs]); [secrets] lists what to blank out of
 * anything logged.
 */
@Serializable
data class GameSpec(
  val title: String,
  val javaHome: String,
  val javaMajor: Int,
  val gameDir: String,
  val jvmArgs: List<String>,
  val mainClass: String,
  val gameArgs: List<String>,
  /** Renderer environment, including POJAV_RENDERER, as produced by the launch planner. */
  val env: Map<String, String>,
  /** Renderer OpenGL library, e.g. libgl4es_114.so. */
  val glLib: String,
  val secrets: List<String> = emptyList(),
  /** Libraries to dlopen before the JVM starts, e.g. a renderer plugin's helpers. */
  val preload: List<String> = emptyList(),
  /** Added to the linker path, e.g. a renderer plugin app's native library directory. */
  val extraLibDirs: List<String> = emptyList(),
  /** Versions with an `arguments` block (1.13+) use GLFW's queued input; older ones poll. */
  val queuedInput: Boolean = true,
)

/** Device facts the command depends on. Plain values so the builder runs on a JVM unit test. */
data class EnginePaths(
  val nativeLibDir: String,
  val cacheDir: String,
  /** Becomes `user.home` and HOME for the game. */
  val homeDir: String,
  val glfwJar: String,
  val resolvConf: String,
  val androidRelease: String,
  val timezone: String,
  val language: String,
  val cores: Int,
  val windowWidth: Int,
  val windowHeight: Int,
)

object JvmCommand {

  /** Lowest-level JVM layout facts of an unpacked runtime: Java 8 keeps libraries in lib/<arch>/, 11+ in lib/. */
  data class JreLayout(val libDir: String, val jvmDir: String)

  fun layout(javaHome: File): JreLayout {
    val arch = listOf("aarch64", "arm64").firstOrNull { File(javaHome, "lib/$it").isDirectory }
    val lib = if (arch != null) "${javaHome.path}/lib/$arch" else "${javaHome.path}/lib"
    val jvm = if (File(lib, "server/libjvm.so").isFile) "$lib/server" else "$lib/client"
    return JreLayout(lib, jvm)
  }

  /** What the dynamic linker searches: JRE first, then the system, then our own libraries. */
  fun ldLibraryPath(layout: JreLayout, nativeLibDir: String, extra: List<String> = emptyList()): String =
    (listOf("${layout.libDir}/jli", layout.libDir, "/system/lib64", "/vendor/lib64", "/vendor/lib64/hw", nativeLibDir) + extra).joinToString(":")

  /**
   * Environment for the game process. The native bridge reads several of these with no null check (a missing
   * `FORCE_VSYNC` or `LIBGL_ES` would crash it), so they always have a value; the renderer's own settings override them.
   */
  fun env(spec: GameSpec, paths: EnginePaths, ld: String): Map<String, String> = linkedMapOf(
    "POJAV_NATIVEDIR" to paths.nativeLibDir,
    "JAVA_HOME" to spec.javaHome,
    "HOME" to paths.homeDir,
    "TMPDIR" to paths.cacheDir,
    "LD_LIBRARY_PATH" to ld,
    "AWTSTUB_WIDTH" to paths.windowWidth.toString(),
    "AWTSTUB_HEIGHT" to paths.windowHeight.toString(),
    "POJAV_RENDERER" to "opengles2",
    "LIBGL_ES" to "2",
    "FORCE_VSYNC" to "false",
    "MESA_GLSL_CACHE_DIR" to paths.cacheDir,
  ).also { it.putAll(spec.env) }

  /**
   * The full argv for `JLI_Launch`: `java <jvm options> -cp <glfw jar>:<libraries> <main class> <game args>`.
   * Options already present in [GameSpec.jvmArgs] win over our defaults, so users and mod loaders can override them.
   */
  fun argv(spec: GameSpec, paths: EnginePaths): List<String> {
    val jvm = withGlfwFirst(spec.jvmArgs, paths.glfwJar).toMutableList()
    val present = jvm.filter { it.startsWith("-D") }.map { it.drop(2).substringBefore('=') }.toSet()
    val defaults = linkedMapOf(
      "java.home" to spec.javaHome,
      "java.io.tmpdir" to paths.cacheDir,
      "jna.boot.library.path" to paths.nativeLibDir,
      "user.home" to paths.homeDir,
      "user.language" to paths.language,
      "user.timezone" to paths.timezone,
      "os.name" to "Linux",
      "os.version" to "Android-${paths.androidRelease}",
      "org.lwjgl.vulkan.libname" to "libvulkan.so",
      "glfwstub.windowWidth" to paths.windowWidth.toString(),
      "glfwstub.windowHeight" to paths.windowHeight.toString(),
      "glfwstub.initEgl" to "false",
      "ext.net.resolvPath" to paths.resolvConf,
      "log4j2.formatMsgNoLookups" to "true", // Log4Shell mitigation for old versions that still ship a vulnerable log4j
      "net.minecraft.clientmodname" to "Ember",
      "fml.earlyprogresswindow" to "false",
      "loader.disable_forked_guis" to "true",
      "java.awt.headless" to "true",
      // The default (posix_spawn) needs jspawnhelper, which does not exist on Android.
      "jdk.lang.Process.launchMechanism" to "FORK",
    )
    defaults.forEach { (k, v) -> if (k !in present) jvm += "-D$k=$v" }

    // Always ours: they depend on the device and renderer, so a stale user value would only break the launch.
    val forced = listOf(
      "-Dorg.lwjgl.opengl.libname=${spec.glLib}",
      "-Dorg.lwjgl.freetype.libname=${paths.nativeLibDir}/libfreetype.so",
      "-XX:ActiveProcessorCount=${paths.cores}",
    )
    val forcedKeys = forced.map { it.substringBefore('=') }
    val kept = jvm.filterNot { a -> forcedKeys.any { a.startsWith(it) } }
    return listOf("java") + kept + forced + spec.mainClass + spec.gameArgs
  }

  /** Puts [glfwJar] at the front of the class path value, adding a `-cp` if the version did not declare one. */
  internal fun withGlfwFirst(args: List<String>, glfwJar: String): List<String> {
    val i = args.indexOfFirst { it == "-cp" || it == "-classpath" || it == "--class-path" }
    if (i == -1 || i + 1 >= args.size) return args + listOf("-cp", glfwJar)
    return args.toMutableList().also { it[i + 1] = "$glfwJar:${it[i + 1]}" }
  }

  /** Blanks secrets before a line is shown to the user or written to a log file. */
  fun redact(line: String, secrets: List<String>): String =
    secrets.filter { it.length >= 8 }.fold(line) { acc, s -> acc.replace(s, "***") }
}
