package app.ember.launcher.core.loader

import app.ember.launcher.core.AppJson
import app.ember.launcher.core.LauncherDirs
import app.ember.launcher.core.mojang.VersionJson
import app.ember.launcher.core.net.getString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.OkHttpClient

/** Forge/NeoForge need their installer's processors run on a JVM, so they are not offered yet. */
enum class LoaderType(val label: String, val metaBase: String?, val idPrefix: String) {
  NONE("Vanilla", null, ""),
  FABRIC("Fabric", "https://meta.fabricmc.net/v2/versions/loader", "fabric-loader"),
  QUILT("Quilt", "https://meta.quiltmc.org/v3/versions/loader", "quilt-loader"),
}

class LoaderService(private val http: OkHttpClient, private val dirs: LauncherDirs) {
  @Serializable private data class Entry(val loader: L) { @Serializable data class L(val version: String, val stable: Boolean = true) }

  /** Loader versions that support [mcVersion], newest first; stable releases before betas. */
  suspend fun versions(type: LoaderType, mcVersion: String): List<String> = withContext(Dispatchers.IO) {
    val base = type.metaBase ?: return@withContext emptyList()
    AppJson.decodeFromString(ListSerializer(Entry.serializer()), http.getString("$base/$mcVersion"))
      .sortedByDescending { it.loader.stable }.map { it.loader.version }
  }

  /** Writes the loader's launcher profile (it `inheritsFrom` the vanilla version) and returns its version id. */
  suspend fun install(type: LoaderType, mcVersion: String, loaderVersion: String): String = withContext(Dispatchers.IO) {
    val base = requireNotNull(type.metaBase) { "Vanilla has no loader profile" }
    val text = http.getString("$base/$mcVersion/$loaderVersion/profile/json")
    val profile = AppJson.decodeFromString(VersionJson.serializer(), text) // reject garbage before it lands on disk
    dirs.versionJson(profile.id).apply { parentFile?.mkdirs(); writeText(text) }
    profile.id
  }
}
