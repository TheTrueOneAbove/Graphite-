package app.ember.launcher.core.engine

import org.tukaani.xz.XZInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Paths

/**
 * Minimal tar reader (ustar, GNU long names, pax paths) for the `.tar.xz` runtime packs.
 * Entries that would land outside [dest] are rejected, so a hostile archive cannot overwrite app files.
 */
object TarXz {
  /** Extracts and returns the number of files written. */
  fun extract(xz: InputStream, dest: File, onFile: (String) -> Unit = {}): Int =
    extractTar(XZInputStream(xz), dest, onFile)

  fun extractTar(tar: InputStream, dest: File, onFile: (String) -> Unit = {}): Int {
    dest.mkdirs()
    val root = dest.canonicalFile
    val block = ByteArray(512)
    var longName: String? = null
    var longLink: String? = null
    var paxPath: String? = null
    var paxLink: String? = null
    var count = 0

    while (true) {
      if (!tar.readFully(block)) break
      if (block.all { it == 0.toByte() }) break // end-of-archive marker
      val type = block[156].toInt().toChar()
      var size = parseSize(block)
      val name = (paxPath ?: longName ?: entryName(block)).also { paxPath = null; longName = null }
      val link = (paxLink ?: longLink ?: cString(block, 157, 100)).also { paxLink = null; longLink = null }
      val mode = parseOctal(block, 100, 8).toInt()

      when (type) {
        'L' -> { longName = tar.readText(size); size = 0 }
        'K' -> { longLink = tar.readText(size); size = 0 }
        'x' -> { // pax extended header: "<len> key=value\n" records for the next entry
          tar.readText(size).lineSequence().forEach { rec ->
            val kv = rec.substringAfter(' ', "")
            when (kv.substringBefore('=')) { "path" -> paxPath = kv.substringAfter('='); "linkpath" -> paxLink = kv.substringAfter('=') }
          }
          size = 0
        }
        'g' -> { tar.skipFully(size); size = 0 }
        '5' -> { safe(root, name).mkdirs() }
        '2' -> {
          val out = safe(root, name)
          out.parentFile?.mkdirs()
          // A link must stay relative and inside the runtime; anything else is skipped rather than followed.
          val target = Paths.get(link)
          if (!target.isAbsolute && out.parentFile!!.toPath().resolve(target).normalize().startsWith(root.toPath())) {
            runCatching { Files.deleteIfExists(out.toPath()); Files.createSymbolicLink(out.toPath(), target) }
          }
        }
        '1' -> {
          val out = safe(root, name)
          val src = safe(root, link)
          out.parentFile?.mkdirs()
          if (src.isFile) src.copyTo(out, overwrite = true)
        }
        '0', '\u0000', '7' -> {
          val out = safe(root, name)
          out.parentFile?.mkdirs()
          out.outputStream().use { o -> tar.copyExactly(o, size) }
          if (mode and 0b001_000_000 != 0) out.setExecutable(true, false)
          size = 0
          count++
          onFile(name)
        }
        else -> Unit // devices, fifos: not in a JRE
      }
      // Entry data is padded to a whole number of 512-byte blocks.
      val data = when (type) { '0', '\u0000', '7', 'L', 'K', 'x', 'g' -> parseSize(block) else -> 0 }
      tar.skipFully((512 - data % 512) % 512)
      if (size > 0) tar.skipFully(size)
    }
    return count
  }

  private fun safe(root: File, name: String): File {
    val f = File(root, name).canonicalFile
    if (f != root && !f.path.startsWith(root.path + File.separator)) throw IOException("Archive entry escapes the target folder: $name")
    return f
  }

  private fun entryName(b: ByteArray): String {
    val name = cString(b, 0, 100)
    val prefix = if (cString(b, 257, 6).startsWith("ustar")) cString(b, 345, 155) else ""
    return if (prefix.isEmpty()) name else "$prefix/$name"
  }

  private fun cString(b: ByteArray, off: Int, len: Int): String {
    var end = off
    while (end < off + len && b[end] != 0.toByte()) end++
    return String(b, off, end - off, Charsets.UTF_8)
  }

  private fun parseOctal(b: ByteArray, off: Int, len: Int): Long =
    cString(b, off, len).trim().takeIf { it.isNotEmpty() }?.toLongOrNull(8) ?: 0

  /** Sizes are octal, or big-endian binary when the high bit of the first byte is set (files over 8 GiB). */
  private fun parseSize(b: ByteArray): Long {
    if (b[124].toInt() and 0x80 != 0) {
      var v = 0L
      for (i in 125 until 136) v = (v shl 8) or (b[i].toLong() and 0xff)
      return v
    }
    return parseOctal(b, 124, 12)
  }

  private fun InputStream.readFully(buf: ByteArray): Boolean {
    var n = 0
    while (n < buf.size) { val r = read(buf, n, buf.size - n); if (r < 0) return n != 0 && throw IOException("Truncated archive"); n += r }
    return true
  }

  private fun InputStream.skipFully(n: Long) {
    var left = n
    val sink = ByteArray(8192)
    while (left > 0) { val r = read(sink, 0, minOf(left, sink.size.toLong()).toInt()); if (r < 0) throw IOException("Truncated archive"); left -= r }
  }

  private fun InputStream.readText(n: Long): String {
    val out = java.io.ByteArrayOutputStream(n.toInt())
    copyExactly(out, n)
    return out.toString("UTF-8").trimEnd('\u0000', '\n')
  }

  private fun InputStream.copyExactly(out: java.io.OutputStream, n: Long) {
    var left = n
    val buf = ByteArray(64 * 1024)
    while (left > 0) {
      val r = read(buf, 0, minOf(left, buf.size.toLong()).toInt())
      if (r < 0) throw IOException("Truncated archive")
      out.write(buf, 0, r); left -= r
    }
  }
}
