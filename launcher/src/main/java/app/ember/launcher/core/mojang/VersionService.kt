package app.ember.launcher.core.mojang

import app.ember.launcher.core.AppJson
import app.ember.launcher.core.LauncherDirs
import app.ember.launcher.core.net.DownloadTask
import app.ember.launcher.core.net.Downloader
import app.ember.launcher.core.net.Progress
import app.ember.launcher.core.net.getString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException

/** A fully resolved, on-disk game version ready for the launch planner. */
data class InstalledVersion(
  val version: VersionJson,
  /** The vanilla version whose client jar is used; differs from `version.id` for Fabric/Quilt profiles. */
  val rootId: String,
  val clientJar: File,
  val libraries: List<File>,
  val assetIndexId: String,
  val logConfig: File?,
)

class VersionService(
  private val http: OkHttpClient,
  private val dirs: LauncherDirs,
  private val downloader: Downloader,
  private val manifestUrl: String = MANIFEST_URL,
  private val resourcesUrl: String = RESOURCES_URL,
) {
  private val manifestCache = File(dirs.root, "version_manifest_v2.json")

  /** Fresh manifest from Mojang; falls back to the last cached copy so an installed game still launches offline. */
  suspend fun manifest(): VersionManifest = withContext(Dispatchers.IO) {
    try {
      val text = http.getString(manifestUrl)
      manifestCache.parentFile?.mkdirs(); manifestCache.writeText(text)
      AppJson.decodeFromString(VersionManifest.serializer(), text)
    } catch (e: IOException) {
      if (!manifestCache.isFile) throw e
      AppJson.decodeFromString(VersionManifest.serializer(), manifestCache.readText())
    }
  }

  private suspend fun rawJson(id: String): VersionJson {
    val f = dirs.versionJson(id)
    if (!f.isFile) {
      val ref = manifest().versions.firstOrNull { it.id == id } ?: throw IOException("Unknown Minecraft version: $id")
      downloader.downloadAll(listOf(DownloadTask(ref.url, f, ref.sha1)))
    }
    return withContext(Dispatchers.IO) { AppJson.decodeFromString(VersionJson.serializer(), f.readText()) }
  }

  /** Loads [id] with its whole `inheritsFrom` chain merged. Returns the merged JSON and the root vanilla id. */
  suspend fun load(id: String): Pair<VersionJson, String> {
    val v = rawJson(id)
    val parent = v.inheritsFrom ?: return v to id
    val (merged, root) = load(parent)
    return v.mergeOver(merged) to root
  }

  /** Downloads the client jar, libraries, asset index + objects and logging config, verifying every hash. */
  suspend fun install(id: String, gameDir: File, onProgress: (Progress) -> Unit): InstalledVersion {
    val (v, root) = load(id)
    val client = v.downloads?.get("client") ?: throw IOException("$id has no client download")
    val assetRef = v.assetIndex ?: throw IOException("$id has no asset index")
    val libs = Libraries.resolve(v)

    val indexFile = dirs.assetIndex(assetRef.id)
    downloader.downloadAll(listOf(DownloadTask(assetRef.url, indexFile, assetRef.sha1, assetRef.size)))
    val index = withContext(Dispatchers.IO) { AppJson.decodeFromString(AssetIndex.serializer(), indexFile.readText()) }

    val clientJar = dirs.clientJar(root)
    val logFile = v.logging?.client?.file?.takeIf { it.id != null && it.url.isNotEmpty() }
    val tasks = buildList {
      add(DownloadTask(client.url, clientJar, client.sha1, client.size))
      libs.forEach { add(DownloadTask(it.url, File(dirs.libraries, it.path), it.sha1, it.size)) }
      logFile?.let { add(DownloadTask(it.url, dirs.logConfig(it.id!!), it.sha1, it.size)) }
      index.objects.values.forEach { add(DownloadTask("$resourcesUrl${it.hash.take(2)}/${it.hash}", dirs.assetObject(it.hash), it.hash, it.size)) }
    }
    downloader.downloadAll(tasks, onProgress)
    materializeLegacyAssets(index, assetRef.id, gameDir)

    return InstalledVersion(v, root, clientJar, libs.map { File(dirs.libraries, it.path) }, assetRef.id, logFile?.let { dirs.logConfig(it.id!!) })
  }

  /** Pre-1.7 assets are addressed by name, not hash: copy them to `assets/virtual/<id>` (and `resources/` for the oldest). */
  private suspend fun materializeLegacyAssets(index: AssetIndex, indexId: String, gameDir: File) = withContext(Dispatchers.IO) {
    if (!index.virtual && !index.mapToResources) return@withContext
    val target = if (index.mapToResources) File(gameDir, "resources") else File(dirs.assets, "virtual/$indexId")
    for ((name, obj) in index.objects) {
      val dest = File(target, name)
      if (dest.isFile && dest.length() == obj.size) continue
      dest.parentFile?.mkdirs()
      dirs.assetObject(obj.hash).copyTo(dest, overwrite = true)
    }
  }

  companion object {
    const val MANIFEST_URL = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
    const val RESOURCES_URL = "https://resources.download.minecraft.net/"
  }
}
