package app.ember.launcher.core.runtime

import app.ember.launcher.core.LauncherDirs
import app.ember.launcher.core.engine.JvmCommand
import app.ember.launcher.core.auth.Account
import app.ember.launcher.core.instance.Instance
import app.ember.launcher.core.mojang.InstalledVersion
import app.ember.launcher.core.mojang.LaunchArgs
import app.ember.launcher.core.mojang.LaunchContext
import java.io.File

/** Everything a game engine needs to start the JVM. Contains the access token: never log it, use [redacted]. */
data class LaunchPlan(
  val javaMajor: Int,
  val workDir: File,
  val jvmArgs: List<String>,
  val mainClass: String,
  val gameArgs: List<String>,
  val env: Map<String, String>,
  val classpath: List<File>,
  val secrets: List<String>,
) {
  val argv: List<String> get() = jvmArgs + mainClass + gameArgs

  fun redacted(): String {
    var s = (env.entries.joinToString(" ") { "${it.key}=${it.value}" } + " java " + argv.joinToString(" "))
    secrets.filter { it.isNotEmpty() }.forEach { s = s.replace(it, "***") }
    return s
  }
}

object JavaRuntimes {
  /** Runtime majors a pack may ship. A version that needs something else still plans fine; the runtime check reports it. */
  val KNOWN = listOf(8, 17, 21, 25)

  fun requiredMajor(i: InstalledVersion): Int = i.version.javaVersion?.majorVersion ?: 8

  /** Smallest known runtime that satisfies [required] (e.g. 16 -> 17). */
  fun pick(required: Int): Int = KNOWN.firstOrNull { it >= required } ?: required

  /**
   * Best guess of the runtime a release needs, from its id alone, so the UI can say "Java 21 is missing" before the first
   * launch. Null for ids it cannot read (snapshots, newer naming schemes): the version's own JSON is the authority at launch.
   */
  fun guessMajor(mcVersion: String): Int? {
    val parts = mcVersion.split('.')
    if (parts.size < 2 || parts[0] != "1") return null
    val minor = parts[1].takeWhile(Char::isDigit).toIntOrNull() ?: return null // "21-pre1" -> 21
    val patch = parts.getOrNull(2)?.takeWhile(Char::isDigit)?.toIntOrNull() ?: 0 // "5-rc1" -> 5
    return pick(when {
      minor >= 21 || (minor == 20 && patch >= 5) -> 21
      minor >= 17 -> 17 // 1.17 asks for 16; pick() rounds that up to the 17 build
      else -> 8
    })
  }

  fun dir(dirs: LauncherDirs, major: Int) = File(dirs.runtimes, "jre$major")

  /** Java 8 keeps its libraries in `lib/aarch64/`, 11+ in `lib/`; [JvmCommand.layout] knows which. */
  fun isInstalled(dirs: LauncherDirs, major: Int): Boolean =
    File(JvmCommand.layout(dir(dirs, major)).jvmDir, "libjvm.so").isFile
}

class LaunchPlanner(private val dirs: LauncherDirs, private val launcherVersion: String) {

  fun plan(
    instance: Instance,
    installed: InstalledVersion,
    account: Account,
    renderer: Renderer,
    /** Extra env the renderer needs at launch time, e.g. MobileGlues' `MG_DIR_PATH`. */
    rendererEnv: Map<String, String> = emptyMap(),
    /** Android-compatible LWJGL/GLFW jars supplied by the runtime pack; they replace the version's own LWJGL. */
    runtimeJars: List<File> = emptyList(),
    nativesDir: File = File(dirs.runtimes, "natives"),
    deviceRamMb: Long = Long.MAX_VALUE,
  ): LaunchPlan {
    val gameDir = dirs.gameDir(instance.id)
    val classpath = (installed.libraries + runtimeJars + installed.clientJar).distinct()
    val ctx = LaunchContext(
      playerName = account.name, uuid = account.uuid, accessToken = account.mcAccessToken, xuid = account.xuid,
      versionName = installed.version.id, versionType = installed.version.type,
      gameDir = gameDir.path, assetsRoot = dirs.assets.path, assetsIndexName = installed.assetIndexId,
      librariesRoot = dirs.libraries.path, nativesDir = nativesDir.path,
      classpath = classpath.joinToString(":") { it.path },
      width = instance.width, height = instance.height, launcherVersion = launcherVersion,
    )

    // Leave a quarter of the RAM to Android itself, or the low-memory killer ends the game mid-session.
    val maxMb = minOf(instance.memoryMb.toLong(), (deviceRamMb * 3 / 4)).toInt().coerceAtLeast(256)
    val minMb = minOf(maxMb, 512)
    val logArg = installed.logConfig?.let { f ->
      installed.version.logging?.client?.argument?.replace("\${path}", f.path)?.takeIf { it.isNotBlank() }
    }
    val jvm = buildList {
      add("-Xms${minMb}M"); add("-Xmx${maxMb}M")
      addAll(instance.gc.flags)
      add("-Dfile.encoding=UTF-8")
      logArg?.let(::add)
      addAll(LaunchArgs.jvm(installed.version, ctx))
      addAll(instance.jvmArgs.trim().split(Regex("\\s+")).filter { it.isNotEmpty() })
    }

    val mainClass = installed.version.mainClass ?: error("${installed.version.id} has no mainClass")
    val major = instance.javaMajor.takeIf { it > 0 } ?: JavaRuntimes.pick(JavaRuntimes.requiredMajor(installed))
    return LaunchPlan(
      javaMajor = major,
      workDir = gameDir,
      jvmArgs = jvm,
      mainClass = mainClass,
      gameArgs = LaunchArgs.game(installed.version, ctx),
      env = renderer.env + mapOf("POJAV_RENDERER" to renderer.pojavId) + rendererEnv + instance.env,
      classpath = classpath,
      secrets = listOf(account.mcAccessToken),
    )
  }
}

sealed interface Readiness {
  data object Ready : Readiness
  data class MissingRuntime(val major: Int) : Readiness
  data object MissingEngine : Readiness
}

object EngineLocator {
  /** [engineAvailable]: this build contains the native bridge and the GLFW class jar (see `launcher/engine/fetch-binaries.sh`). */
  fun readiness(dirs: LauncherDirs, plan: LaunchPlan, engineAvailable: Boolean): Readiness = when {
    !engineAvailable -> Readiness.MissingEngine
    !JavaRuntimes.isInstalled(dirs, plan.javaMajor) -> Readiness.MissingRuntime(plan.javaMajor)
    else -> Readiness.Ready
  }
}
