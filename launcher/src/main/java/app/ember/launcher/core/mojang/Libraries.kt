package app.ember.launcher.core.mojang

/** A library that must be on disk and on the classpath. [path] is relative to the libraries dir. */
data class ResolvedLibrary(val name: String, val path: String, val url: String, val sha1: String?, val size: Long)

object Libraries {
  const val MOJANG_LIBS = "https://libraries.minecraft.net/"

  /** `group:artifact:version[:classifier][@ext]` -> `group/as/path/artifact/version/artifact-version[-classifier].ext` */
  fun mavenPath(name: String): String {
    val (coords, ext) = name.substringBefore('@') to name.substringAfter('@', "jar")
    val p = coords.split(':')
    require(p.size >= 3) { "Bad maven coordinate: $name" }
    val (group, artifact, version) = Triple(p[0], p[1], p[2])
    val classifier = p.getOrNull(3)?.let { "-$it" } ?: ""
    return "${group.replace('.', '/')}/$artifact/$version/$artifact-$version$classifier.$ext"
  }

  /**
   * LWJGL and every `natives-*` jar are x86/desktop builds that cannot run on Android. A runtime pack supplies
   * Android-compatible LWJGL and its natives instead, so they are dropped from the version's own library list.
   */
  fun replacedByRuntime(lib: Library): Boolean {
    val group = lib.name.substringBefore(':')
    val classifier = lib.name.substringBefore('@').split(':').getOrNull(3)
    return group.startsWith("org.lwjgl") || classifier?.startsWith("natives") == true || lib.natives != null
  }

  fun resolve(version: VersionJson, features: Set<String> = emptySet()): List<ResolvedLibrary> =
    version.libraries
      .filter { Rules.allowed(it.rules, features) && !replacedByRuntime(it) }
      .map { lib ->
        val art = lib.downloads?.artifact
        val path = art?.path ?: mavenPath(lib.name)
        val base = (lib.url ?: MOJANG_LIBS).let { if (it.endsWith("/")) it else "$it/" }
        ResolvedLibrary(lib.name, path, art?.url?.takeIf { it.isNotEmpty() } ?: (base + path), art?.sha1 ?: lib.sha1, art?.size ?: lib.size)
      }
      .distinctBy { it.path }
}
