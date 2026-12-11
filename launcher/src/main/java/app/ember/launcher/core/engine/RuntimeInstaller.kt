package app.ember.launcher.core.engine

import app.ember.launcher.core.LauncherDirs
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipFile

/** An installed Android JRE, as described by its `release` file. */
data class InstalledRuntime(val major: Int, val arch: String, val dir: File)

/**
 * Installs Android builds of OpenJDK into `runtimes/jre<major>`.
 *
 * The packs are PojavLauncher's: per Java version a `universal.tar.xz` (class libraries) and a `bin-<abi>.tar.xz`
 * (native libraries). They ship inside PojavLauncher's release APK, so [installFromApk] reads them straight out of it.
 * OpenJDK is GPLv2 + Classpath Exception; the runtime is installed on the device, never bundled in this app.
 */
class RuntimeInstaller(private val dirs: LauncherDirs, private val abi: String = "arm64", private val unpack200: File? = null) {

  /** Installs every runtime found in a PojavLauncher APK and returns what was installed. */
  fun installFromApk(apk: File, onStatus: (String) -> Unit = {}): List<InstalledRuntime> {
    ZipFile(apk).use { zip ->
      val packs = zip.entries().asSequence().mapNotNull { e ->
        Regex("""^assets/components/(jre[^/]*)/(universal|bin-$abi)\.tar\.xz$""").matchEntire(e.name)?.let { it.groupValues[1] to e }
      }.groupBy({ it.first }, { it.second })
      if (packs.isEmpty()) throw IOException("No Java runtimes found in ${apk.name}. Is it a PojavLauncher APK?")
      return packs.entries.sortedBy { it.key }.map { (folder, entries) ->
        val universal = entries.firstOrNull { it.name.endsWith("/universal.tar.xz") } ?: throw IOException("$folder has no universal pack")
        val bins = entries.firstOrNull { it.name.endsWith("/bin-$abi.tar.xz") } ?: throw IOException("$folder has no $abi pack")
        install(onStatus, folder, { zip.getInputStream(universal) }, { zip.getInputStream(bins) })
      }
    }
  }

  /** Installs one runtime from a universal + binary pack pair. The old version stays until the new one is complete. */
  fun install(
    onStatus: (String) -> Unit,
    label: String,
    universal: () -> java.io.InputStream,
    bins: () -> java.io.InputStream,
  ): InstalledRuntime {
    val staging = File(dirs.runtimes, "staging-${System.nanoTime()}")
    try {
      onStatus("Unpacking $label (classes)")
      universal().use { TarXz.extract(it, staging) }
      onStatus("Unpacking $label (native libraries)")
      bins().use { TarXz.extract(it, staging) }

      val info = describe(staging) ?: throw IOException("$label has no readable 'release' file")
      postPrepare(staging, info.arch, onStatus)
      val layout = JvmCommand.layout(staging)
      if (!File(layout.jvmDir, "libjvm.so").isFile) throw IOException("$label is missing libjvm.so")

      val target = File(dirs.runtimes, "jre${info.major}")
      onStatus("Finishing Java ${info.major}")
      target.deleteRecursively()
      if (!staging.renameTo(target)) throw IOException("Could not move the runtime into place")
      return InstalledRuntime(info.major, info.arch, target)
    } finally {
      staging.deleteRecursively()
    }
  }

  private fun describe(dir: File): InstalledRuntime? {
    val release = File(dir, "release").takeIf { it.isFile }?.readText() ?: return null
    fun field(k: String) = Regex("""$k="([^"]*)"""").find(release)?.groupValues?.get(1)
    val v = field("JAVA_VERSION") ?: return null
    val major = parseMajor(v) ?: return null
    return InstalledRuntime(major, field("OS_ARCH") ?: "aarch64", dir)
  }

  /** The upstream layout quirks: Java 8 ships `.pack` jars; the app's FreeType must replace the JRE's versioned one. */
  private fun postPrepare(dir: File, arch: String, onStatus: (String) -> Unit) {
    val libDir = if (File(dir, "lib/$arch").isDirectory) File(dir, "lib/$arch") else File(dir, "lib")
    val ftIn = File(libDir, "libfreetype.so.6")
    val ftOut = File(libDir, "libfreetype.so")
    if (ftIn.isFile && (!ftOut.exists() || ftIn.length() != ftOut.length())) ftIn.renameTo(ftOut)

    val packs = dir.walkTopDown().filter { it.isFile && it.extension == "pack" }.toList()
    if (packs.isNotEmpty() && unpack200 != null) {
      onStatus("Expanding ${packs.size} Java 8 libraries")
      packs.forEach { p ->
        val jar = File(p.path.removeSuffix(".pack"))
        val proc = ProcessBuilder(unpack200.path, "-r", p.path, jar.path).directory(unpack200.parentFile).redirectErrorStream(true).start()
        proc.inputStream.readBytes()
        if (proc.waitFor() != 0) throw IOException("unpack200 failed on ${p.name}")
      }
    }
  }

  companion object {
    /** `1.8.0_432` -> 8, `17.0.13` -> 17, `21` -> 21. */
    fun parseMajor(version: String): Int? {
      val parts = version.split('.', '_', '-', '+')
      val first = parts.firstOrNull()?.toIntOrNull() ?: return null
      return if (first == 1) parts.getOrNull(1)?.toIntOrNull() else first
    }

    fun sha256(file: File): String {
      val md = MessageDigest.getInstance("SHA-256")
      file.inputStream().use { i -> val b = ByteArray(1 shl 16); while (true) { val n = i.read(b); if (n < 0) break; md.update(b, 0, n) } }
      return md.digest().joinToString("") { "%02x".format(it) }
    }
  }
}

/** Where to fetch runtime packs from. The hash is unset until someone has downloaded the file once and recorded it. */
object RuntimeSource {
  /** PojavLauncher "Gladiolus" (the last stable release). It contains Java 8, 17 and 21 runtimes for arm64. */
  const val POJAV_APK_URL = "https://github.com/PojavLauncherTeam/PojavLauncher/releases/download/gladiolus/PojavLauncher.apk"
  const val POJAV_APK_SIZE = 154_187_535L

  /** Fill in after verifying the download (`sha256sum PojavLauncher.apk`). When set, a different file is rejected. */
  const val POJAV_APK_SHA256: String = ""
}
