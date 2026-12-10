package app.ember.launcher.core.instance

import app.ember.launcher.core.AppJson
import app.ember.launcher.core.LauncherDirs
import app.ember.launcher.core.loader.LoaderType
import kotlinx.serialization.Serializable
import java.io.File
import java.util.UUID

enum class GcPreset(val label: String, val flags: List<String>) {
  SERIAL("Low memory (Serial)", listOf("-XX:+UseSerialGC")),
  G1("Smooth frames (G1)", listOf("-XX:+UseG1GC", "-XX:MaxGCPauseMillis=50", "-XX:+ParallelRefProcEnabled")),
  PARALLEL("Throughput (Parallel)", listOf("-XX:+UseParallelGC")),
}

/** One playable setup: a game version (+ optional loader) with its own folder and per-instance settings. */
@Serializable
data class Instance(
  val id: String = UUID.randomUUID().toString(),
  val name: String,
  val mcVersion: String,
  val loader: LoaderType = LoaderType.NONE,
  val loaderVersion: String? = null,
  /** What [app.ember.launcher.core.mojang.VersionService] loads: the vanilla id, or the loader profile id. */
  val versionId: String,
  val memoryMb: Int = 2048,
  /** 0 = use the screen size. */
  val width: Int = 0,
  val height: Int = 0,
  /** 0 = choose from the version's requirement. */
  val javaMajor: Int = 0,
  val rendererId: String = "gl4es",
  val gc: GcPreset = GcPreset.SERIAL,
  val jvmArgs: String = "",
  val env: Map<String, String> = emptyMap(),
  /** Extra renderer options keyed by renderer, e.g. MobileGlues' `enableANGLE`. */
  val rendererOptions: Map<String, String> = emptyMap(),
  val createdAtMs: Long = System.currentTimeMillis(),
  val lastPlayedMs: Long = 0,
)

/** One `instance.json` per instance folder, so deleting a folder in a file manager deletes the instance cleanly. */
class InstanceStore(private val dirs: LauncherDirs) {
  private fun file(id: String) = File(dirs.instanceDir(id), "instance.json")

  fun list(): List<Instance> = dirs.instances.listFiles { f -> f.isDirectory }.orEmpty().mapNotNull { d ->
    runCatching { AppJson.decodeFromString(Instance.serializer(), File(d, "instance.json").readText()) }.getOrNull()
  }.sortedWith(compareByDescending<Instance> { it.lastPlayedMs }.thenByDescending { it.createdAtMs })

  fun save(i: Instance) {
    val f = file(i.id)
    f.parentFile?.mkdirs()
    dirs.gameDir(i.id).mkdirs()
    val tmp = File(f.path + ".tmp")
    tmp.writeText(AppJson.encodeToString(Instance.serializer(), i))
    if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
  }

  fun delete(id: String) { dirs.instanceDir(id).deleteRecursively() }

  /** Copies the settings only; worlds and mods stay with the original. */
  fun duplicate(i: Instance): Instance = i.copy(id = UUID.randomUUID().toString(), name = "${i.name} copy", createdAtMs = System.currentTimeMillis(), lastPlayedMs = 0)
    .also(::save)
}
