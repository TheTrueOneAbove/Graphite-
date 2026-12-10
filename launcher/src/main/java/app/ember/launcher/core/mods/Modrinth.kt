package app.ember.launcher.core.mods

import app.ember.launcher.core.AppJson
import app.ember.launcher.core.loader.LoaderType
import app.ember.launcher.core.net.DownloadTask
import app.ember.launcher.core.net.Downloader
import app.ember.launcher.core.net.Progress
import app.ember.launcher.core.net.getString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException

// Field names follow https://docs.modrinth.com/api/ (checked against live responses for project "distanthorizons").
@Serializable
data class ModHit(
  @SerialName("project_id") val projectId: String,
  val slug: String,
  val title: String,
  val description: String = "",
  val downloads: Long = 0,
  val author: String = "",
  @SerialName("icon_url") val iconUrl: String? = null,
)

@Serializable private data class SearchResult(val hits: List<ModHit> = emptyList())

@Serializable
data class ModFile(val url: String, val filename: String, val primary: Boolean = false, val size: Long = 0, val hashes: Map<String, String> = emptyMap())

@Serializable
data class ModDependency(
  @SerialName("version_id") val versionId: String? = null,
  @SerialName("project_id") val projectId: String? = null,
  @SerialName("dependency_type") val type: String = "optional",
)

@Serializable
data class ModVersion(
  val id: String,
  @SerialName("project_id") val projectId: String,
  val name: String = "",
  @SerialName("version_number") val versionNumber: String = "",
  @SerialName("version_type") val versionType: String = "release",
  val loaders: List<String> = emptyList(),
  @SerialName("game_versions") val gameVersions: List<String> = emptyList(),
  val files: List<ModFile> = emptyList(),
  val dependencies: List<ModDependency> = emptyList(),
)

/** One jar to place in `mods/`. [file] has already passed the host and file-name checks. */
data class PlannedMod(val projectId: String, val version: ModVersion, val file: ModFile)

/** The mod the user asked for first, then its required dependencies. */
data class ModPlan(val items: List<PlannedMod>) {
  val main: PlannedMod get() = items.first()
  val totalBytes: Long get() = items.sumOf { it.file.size }
}

/**
 * Minimal Modrinth client: search, pick a compatible build, resolve required dependencies, download with SHA-1 checks.
 * Only https files from modrinth.com hosts are ever downloaded, whatever the API says.
 */
class ModrinthService(private val http: OkHttpClient, private val base: String = "https://api.modrinth.com/v2") {

  /** The loader tags a mod must carry to run on [loader]. Quilt loads Fabric mods. */
  fun loaderTags(loader: LoaderType): List<String> = when (loader) {
    LoaderType.FABRIC -> listOf("fabric")
    LoaderType.QUILT -> listOf("quilt", "fabric")
    LoaderType.NONE -> emptyList()
  }

  suspend fun search(query: String, mc: String, loader: LoaderType, offset: Int = 0, limit: Int = 20): List<ModHit> {
    val tags = loaderTags(loader)
    if (tags.isEmpty() || query.isBlank()) return emptyList()
    val facets = listOf(listOf("project_type:mod"), listOf("versions:$mc"), tags.map { "categories:$it" })
    val url = endpoint("search") {
      addQueryParameter("query", query.trim())
      addQueryParameter("facets", Json.encodeToString(ListSerializer(ListSerializer(String.serializer())), facets))
      addQueryParameter("limit", limit.toString()); addQueryParameter("offset", offset.toString())
    }
    return AppJson.decodeFromString(SearchResult.serializer(), get(url)).hits
  }

  /** Newest compatible build of [project] (slug or id), or null when none exists for this Minecraft version and loader. */
  suspend fun latest(project: String, mc: String, loader: LoaderType): ModVersion? {
    val tags = loaderTags(loader)
    if (tags.isEmpty()) return null
    val str = ListSerializer(String.serializer())
    val url = endpoint("project/$project/version") {
      addQueryParameter("loaders", Json.encodeToString(str, tags))
      addQueryParameter("game_versions", Json.encodeToString(str, listOf(mc)))
    }
    val all = AppJson.decodeFromString(ListSerializer(ModVersion.serializer()), get(url))
    // The API lists newest first; releases beat betas beat alphas, and sortedBy is stable so recency is kept within a rank.
    return all.filter { pickFile(it) != null }.sortedBy { rank(it.versionType) }.firstOrNull()
  }

  /** [latest] plus every required dependency, or null when [project] itself has no compatible build. Throws if a dependency has none. */
  suspend fun plan(project: String, mc: String, loader: LoaderType): ModPlan? {
    val main = latest(project, mc, loader) ?: return null
    val items = LinkedHashMap<String, PlannedMod>()
    suspend fun add(v: ModVersion, depth: Int) {
      if (v.projectId in items) return
      items[v.projectId] = PlannedMod(v.projectId, v, pickFile(v)!!)
      if (depth >= MAX_DEPTH) return
      for (d in v.dependencies.filter { it.type == "required" }) {
        val dep = when {
          d.versionId != null -> version(d.versionId)
          d.projectId != null -> if (d.projectId in items) continue else latest(d.projectId, mc, loader)
            ?: throw IOException("A required mod (${d.projectId}) has no build for Minecraft $mc on ${loader.label}.")
          else -> continue
        }
        add(dep, depth + 1)
      }
    }
    add(main, 0)
    return ModPlan(items.values.toList())
  }

  private suspend fun version(id: String): ModVersion =
    AppJson.decodeFromString(ModVersion.serializer(), get(endpoint("version/$id") {}))

  /** Downloads every jar of [plan] into [modsDir] and records it in [index]; an older jar of the same project is removed. */
  suspend fun install(plan: ModPlan, modsDir: File, index: ModIndex, downloader: Downloader, onProgress: (Progress) -> Unit) {
    val tasks = plan.items.map { DownloadTask(it.file.url, File(modsDir, safeName(it.file.filename)), it.file.hashes["sha1"], it.file.size) }
    withContext(Dispatchers.IO) { modsDir.mkdirs() }
    downloader.downloadAll(tasks, onProgress)
    withContext(Dispatchers.IO) {
      plan.items.forEach { index.record(it.projectId, safeName(it.file.filename), modsDir) }
    }
  }

  private fun pickFile(v: ModVersion): ModFile? =
    (v.files.firstOrNull { it.primary } ?: v.files.firstOrNull())?.takeIf { it.filename.endsWith(".jar", ignoreCase = true) && trusted(it.url) }

  private fun trusted(url: String): Boolean = url.toHttpUrl().let { it.isHttps && (it.host == "modrinth.com" || it.host.endsWith(".modrinth.com")) }

  private fun rank(type: String) = when (type) { "release" -> 0; "beta" -> 1; else -> 2 }

  private fun endpoint(path: String, params: HttpUrl.Builder.() -> Unit): String =
    "$base/$path".toHttpUrl().newBuilder().apply(params).build().toString()

  private suspend fun get(url: String): String = withContext(Dispatchers.IO) { http.getString(url) }

  companion object {
    const val MAX_DEPTH = 4

    /** Keeps only the last path segment and safe characters: a hostile file name can't leave the mods folder. */
    fun safeName(name: String): String =
      name.substringAfterLast('/').substringAfterLast('\\').replace(Regex("[^A-Za-z0-9._+()\\- ]"), "_").trim().ifEmpty { "mod.jar" }
  }
}

/** Remembers which jar each Modrinth project was installed as, so an update replaces the old jar instead of duplicating the mod. */
class ModIndex(private val file: File) {
  private val ser = MapSerializer(String.serializer(), String.serializer())

  fun load(): Map<String, String> = runCatching { AppJson.decodeFromString(ser, file.readText()) }.getOrDefault(emptyMap())

  /** Projects whose recorded jar still exists. */
  fun installed(modsDir: File): Map<String, String> = load().filterValues { File(modsDir, it).isFile || File(modsDir, "$it.disabled").isFile }

  fun record(projectId: String, filename: String, modsDir: File) {
    val map = load().toMutableMap()
    map[projectId]?.takeIf { it != filename }?.let { old -> File(modsDir, old).delete(); File(modsDir, "$old.disabled").delete() }
    map[projectId] = filename
    file.parentFile?.mkdirs()
    file.writeText(AppJson.encodeToString(ser, map))
  }
}
