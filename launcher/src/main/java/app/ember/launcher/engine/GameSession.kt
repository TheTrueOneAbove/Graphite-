package app.ember.launcher.engine

import android.app.Application
import android.system.Os
import android.util.Log
import app.ember.launcher.core.engine.EnginePaths
import app.ember.launcher.core.engine.GameSpec
import app.ember.launcher.core.engine.JvmCommand
import com.oracle.dalvik.VMLauncher
import net.kdt.pojavlaunch.Logger
import net.kdt.pojavlaunch.utils.JREUtils
import java.io.File
import java.io.IOException

/**
 * Starts the JVM inside this (the `:game`) process. Follows PojavLauncher's launch sequence: environment, linker path,
 * renderer library, the JRE's own libraries, exit and signal hooks, working directory, then `JLI_Launch`.
 * [run] blocks for the whole game. Normally the JVM never returns: the exit hook ends the process.
 */
object GameSession {
  private const val TAG = "EmberGame"
  private const val GL4ES = "libgl4es_114.so"

  /** Writes to the game log and logcat. Only valid after [Logger.begin]. */
  fun log(line: String) { Log.i(TAG, line); runCatching { Logger.appendToLog(line) } }

  fun run(app: Application, spec: GameSpec, paths: EnginePaths): Int {
    val home = File(spec.javaHome)
    val layout = JvmCommand.layout(home)
    if (!File(layout.jvmDir, "libjvm.so").isFile) throw IOException("The Java ${spec.javaMajor} runtime is missing or incomplete. Reinstall it in Settings.")

    val ld = JvmCommand.ldLibraryPath(layout, paths.nativeLibDir, spec.extraLibDirs)
    val env = JvmCommand.env(spec, paths, ld) + ("PATH" to "${home.path}/bin:${Os.getenv("PATH").orEmpty()}")
    env.forEach { (k, v) -> Os.setenv(k, v, true) }
    JREUtils.setLdLibraryPath("${layout.jvmDir}:$ld")

    val effective = loadRenderer(spec, paths)
    initJavaRuntime(layout.libDir, layout.jvmDir, home, paths.nativeLibDir, ld)
    JREUtils.setupExitMethod(app)
    JREUtils.initializeHooks()
    if (JREUtils.chdir(spec.gameDir) != 0) throw IOException("Could not enter the game folder ${spec.gameDir}")

    val argv = JvmCommand.argv(effective, paths)
    log("Java ${spec.javaMajor} · renderer ${effective.env["POJAV_RENDERER"]} (${effective.glLib})")
    log("java " + JvmCommand.redact(argv.drop(1).joinToString(" "), spec.secrets))
    val code = VMLauncher.launchJVM(argv.toTypedArray())
    log("Java exit code: $code")
    return code
  }

  /** Loads the renderer library; if a plugin renderer cannot be loaded, falls back to GL4ES rather than crashing later. */
  private fun loadRenderer(spec: GameSpec, paths: EnginePaths): GameSpec {
    spec.preload.forEach { if (!JREUtils.dlopen(it)) log("Could not preload $it") }
    if (JREUtils.dlopen(spec.glLib) || JREUtils.dlopen("${paths.nativeLibDir}/${spec.glLib}")) return spec
    if (spec.glLib.endsWith(GL4ES)) throw IOException("Could not load the GL4ES renderer ($GL4ES)")
    log("Could not load ${spec.glLib}; falling back to GL4ES")
    check(JREUtils.dlopen("${paths.nativeLibDir}/$GL4ES")) { "Could not load the GL4ES renderer ($GL4ES)" }
    val fallback = mapOf("POJAV_RENDERER" to "opengles2", "LIBGL_ES" to "2")
    fallback.forEach { (k, v) -> Os.setenv(k, v, true) }
    return spec.copy(glLib = GL4ES, env = spec.env + fallback)
  }

  /** Loading these in a fixed order, before the JVM asks for them, avoids linker namespace surprises on Android. */
  private fun initJavaRuntime(libDir: String, jvmDir: String, home: File, nativeLibDir: String, ld: String) {
    fun find(name: String) = ld.split(':').map { File(it, name) }.firstOrNull { it.isFile }?.path ?: name
    JREUtils.dlopen(find("libjli.so"))
    if (!JREUtils.dlopen("libjvm.so")) JREUtils.dlopen("$jvmDir/libjvm.so")
    listOf("libverify", "libjava", "libnet", "libnio", "libawt", "libawt_headless", "libfreetype", "libfontmanager")
      .forEach { JREUtils.dlopen(find("$it.so")) }
    File(home, "lib").walkTopDown().filter { it.isFile && it.extension == "so" }.forEach { JREUtils.dlopen(it.path) }
    JREUtils.dlopen("$nativeLibDir/libopenal.so")
  }
}
