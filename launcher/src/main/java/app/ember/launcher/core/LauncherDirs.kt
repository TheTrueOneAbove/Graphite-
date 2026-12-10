package app.ember.launcher.core

import java.io.File

/**
 * [root] holds game data (shared versions/libraries/assets + per-instance folders) and lives in app-specific external
 * storage so users can reach mods and worlds with a file manager. [runtimes] must be internal storage: Android only
 * lets code be dlopen'd from there.
 */
class LauncherDirs(val root: File, val runtimes: File) {
  val versions = File(root, "versions")
  val libraries = File(root, "libraries")
  val assets = File(root, "assets")
  val instances = File(root, "instances")

  fun versionJson(id: String) = File(versions, "$id/$id.json")
  fun clientJar(id: String) = File(versions, "$id/$id.jar")
  fun assetIndex(id: String) = File(assets, "indexes/$id.json")
  fun assetObject(hash: String) = File(assets, "objects/${hash.take(2)}/$hash")
  fun logConfig(id: String) = File(assets, "log_configs/$id")
  fun instanceDir(id: String) = File(instances, id)
  fun gameDir(id: String) = File(instanceDir(id), "game")
}
