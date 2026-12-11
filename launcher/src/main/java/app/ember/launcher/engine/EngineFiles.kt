package app.ember.launcher.engine

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import app.ember.launcher.core.AppJson
import app.ember.launcher.core.engine.EnginePaths
import app.ember.launcher.core.engine.GameSpec
import java.io.File
import java.util.Locale
import java.util.TimeZone

/** Files and facts shared by the launcher process (which writes the launch request) and the game process (which reads it). */
object EngineFiles {
  private const val GLFW_DIR = "components/lwjgl3"
  private const val GLFW_JAR = "lwjgl-glfw-classes.jar"

  /** The native bridge and the GLFW class jar are fetched into the build by `launcher/engine/fetch-binaries.sh`. */
  fun available(ctx: Context): Boolean =
    File(ctx.applicationInfo.nativeLibraryDir, "libpojavexec.so").isFile &&
      runCatching { ctx.assets.list(GLFW_DIR)?.contains(GLFW_JAR) == true }.getOrDefault(false)

  private fun engineDir(ctx: Context) = File(ctx.filesDir, "engine").also { it.mkdirs() }
  private fun specFile(ctx: Context) = File(engineDir(ctx), "launch.json")
  fun logFile(ctx: Context) = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "ember/latestlog.txt")

  /** The request carries the access token, so it lives in app-private storage and is deleted once read. */
  fun writeSpec(ctx: Context, spec: GameSpec) {
    val f = specFile(ctx)
    val tmp = File(f.path + ".tmp")
    tmp.writeText(AppJson.encodeToString(GameSpec.serializer(), spec))
    check(tmp.renameTo(f)) { "Could not write the launch request" }
  }

  /** A request left behind (the game never started) would keep an access token on disk. */
  fun clearStaleRequest(ctx: Context) { specFile(ctx).delete() }

  fun takeSpec(ctx: Context): GameSpec? {
    val f = specFile(ctx)
    if (!f.isFile) return null
    return try { AppJson.decodeFromString(GameSpec.serializer(), f.readText()) } finally { f.delete() }
  }

  /** Extracts the GLFW class jar from the APK (the JVM cannot read assets); redone when the bundled version changes. */
  fun glfwJar(ctx: Context): File {
    val jar = File(engineDir(ctx), GLFW_JAR)
    val stamp = File(engineDir(ctx), "glfw.version")
    val bundled = runCatching { ctx.assets.open("$GLFW_DIR/version").bufferedReader().use { it.readText().trim() } }.getOrDefault("")
    if (!jar.isFile || stamp.takeIf { it.isFile }?.readText() != bundled) {
      val tmp = File(jar.path + ".tmp")
      ctx.assets.open("$GLFW_DIR/$GLFW_JAR").use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
      check(tmp.renameTo(jar) || (jar.delete() && tmp.renameTo(jar))) { "Could not unpack the GLFW jar" }
      stamp.writeText(bundled)
    }
    return jar
  }

  /** Java's resolver reads this file (`-Dext.net.resolvPath`). The network's own DNS servers first, a public pair as fallback. */
  fun resolvConf(ctx: Context): File {
    val servers = runCatching {
      val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
      cm.getLinkProperties(cm.activeNetwork)?.dnsServers.orEmpty()
        .filterNot { it.isLinkLocalAddress }.mapNotNull { it.hostAddress?.substringBefore('%') }
    }.getOrDefault(emptyList()).ifEmpty { listOf("1.1.1.1", "8.8.8.8") }
    val f = File(engineDir(ctx), "resolv.conf")
    f.writeText(servers.joinToString("\n") { "nameserver $it" } + "\n")
    return f
  }

  fun paths(ctx: Context, windowWidth: Int, windowHeight: Int) = EnginePaths(
    nativeLibDir = ctx.applicationInfo.nativeLibraryDir,
    cacheDir = ctx.cacheDir.path,
    homeDir = File(ctx.filesDir, "home").also { it.mkdirs() }.path,
    glfwJar = glfwJar(ctx).path,
    resolvConf = resolvConf(ctx).path,
    androidRelease = Build.VERSION.RELEASE,
    timezone = TimeZone.getDefault().id,
    language = Locale.getDefault().language,
    cores = Runtime.getRuntime().availableProcessors(),
    windowWidth = windowWidth,
    windowHeight = windowHeight,
  )
}
