package app.ember.launcher.core.files

import java.io.File
import java.io.IOException
import java.io.InputStream

enum class Category(val label: String, val dir: String, val canDisable: Boolean = false) {
  MODS("Mods", "mods", canDisable = true),
  RESOURCE_PACKS("Resource packs", "resourcepacks"),
  SHADERS("Shader packs", "shaderpacks"),
  WORLDS("Worlds", "saves"),
  SCREENSHOTS("Screenshots", "screenshots"),
}

data class FileEntry(val file: File, val enabled: Boolean) {
  val name: String get() = file.name.removeSuffix(DISABLED)
  val size: Long get() = if (file.isDirectory) file.walkTopDown().filter { it.isFile }.sumOf { it.length() } else file.length()
  val modified: Long get() = file.lastModified()
}

private const val DISABLED = ".disabled"

object InstanceFiles {
  fun dir(gameDir: File, c: Category) = File(gameDir, c.dir)

  fun list(gameDir: File, c: Category): List<FileEntry> =
    dir(gameDir, c).listFiles().orEmpty()
      .filter { !it.name.startsWith(".") && (c == Category.WORLDS) == it.isDirectory }
      .map { FileEntry(it, enabled = !it.name.endsWith(DISABLED)) }
      .sortedBy { it.name.lowercase() }

  /** Mods are switched off by renaming `x.jar` to `x.jar.disabled`, which every loader ignores. */
  fun setEnabled(e: FileEntry, enabled: Boolean): FileEntry {
    if (e.enabled == enabled) return e
    val target = File(e.file.parentFile, if (enabled) e.file.name.removeSuffix(DISABLED) else e.file.name + DISABLED)
    if (!e.file.renameTo(target)) throw IOException("Could not rename ${e.file.name}")
    return FileEntry(target, enabled)
  }

  fun delete(e: FileEntry) { if (!e.file.deleteRecursively()) throw IOException("Could not delete ${e.file.name}") }

  /** Copies a picked file into the category folder. The display name comes from another app, so it is sanitised. */
  fun import(gameDir: File, c: Category, displayName: String, input: InputStream): File {
    val target = dir(gameDir, c).apply { mkdirs() }
    val name = displayName.substringAfterLast('/').substringAfterLast('\\').trim().trimStart('.')
    if (name.isEmpty()) throw IOException("Invalid file name")
    val dest = File(target, name)
    if (dest.canonicalFile.parentFile != target.canonicalFile) throw IOException("Invalid file name")
    dest.outputStream().use { out -> input.use { it.copyTo(out) } }
    return dest
  }
}
