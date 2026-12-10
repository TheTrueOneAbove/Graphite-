package app.ember.launcher.core.net

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class DownloadTask(
  val url: String,
  val dest: File,
  val sha1: String? = null,
  val size: Long = 0,
)

data class Progress(val filesDone: Int, val filesTotal: Int, val bytesDone: Long, val bytesTotal: Long) {
  val fraction: Float get() = if (bytesTotal > 0) (bytesDone.toFloat() / bytesTotal).coerceIn(0f, 1f)
  else if (filesTotal > 0) filesDone.toFloat() / filesTotal else 1f
}

class Downloader(private val client: OkHttpClient, private val concurrency: Int = 8, private val retries: Int = 3) {

  /** Downloads everything missing/corrupt in parallel. Throws the first unrecoverable error and cancels the rest. */
  suspend fun downloadAll(tasks: List<DownloadTask>, onProgress: (Progress) -> Unit = {}) {
    val unique = tasks.distinctBy { it.dest.path }
    val bytesTotal = unique.sumOf { it.size }
    val bytes = AtomicLong()
    val files = AtomicInteger()
    fun report() = onProgress(Progress(files.get(), unique.size, bytes.get(), bytesTotal))
    report()
    val gate = Semaphore(concurrency)
    coroutineScope {
      unique.map { t ->
        async(Dispatchers.IO) {
          gate.withPermit {
            if (isValid(t)) bytes.addAndGet(t.size) else fetchWithRetry(t) { n -> bytes.addAndGet(n); report() }
            files.incrementAndGet(); report()
          }
        }
      }.awaitAll()
    }
  }

  /** Files are written to `.part` and renamed after the hash check, so a file at `dest` with the right size is trusted. */
  private fun isValid(t: DownloadTask): Boolean = t.dest.isFile && (t.size <= 0 || t.dest.length() == t.size)

  private suspend fun fetchWithRetry(t: DownloadTask, onBytes: (Long) -> Unit) {
    var last: IOException? = null
    repeat(retries) { attempt ->
      var got = 0L
      try {
        fetch(t) { n -> got += n; onBytes(n) }
        return
      } catch (e: IOException) {
        last = e
        onBytes(-got) // roll the progress back, the retry re-counts it
        delay(400L shl attempt)
      }
    }
    throw IOException("Failed to download ${t.url}: ${last?.message}", last)
  }

  private suspend fun fetch(t: DownloadTask, onBytes: (Long) -> Unit) = withContext(Dispatchers.IO) {
    t.dest.parentFile?.mkdirs()
    val part = File(t.dest.path + ".part")
    val md = MessageDigest.getInstance("SHA-1")
    val call = client.newCall(Request.Builder().url(t.url).build())
    try {
      call.execute().use { resp ->
        if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
        val body = resp.body ?: throw IOException("Empty body")
        body.byteStream().use { input ->
          part.outputStream().buffered().use { out ->
            val buf = ByteArray(64 * 1024)
            while (true) {
              ensureActive()
              val n = input.read(buf)
              if (n < 0) break
              md.update(buf, 0, n); out.write(buf, 0, n); onBytes(n.toLong())
            }
          }
        }
      }
      val actual = md.digest().toHex()
      if (t.sha1 != null && !actual.equals(t.sha1, ignoreCase = true)) throw IOException("SHA-1 mismatch (got $actual)")
      if (t.size > 0 && part.length() != t.size) throw IOException("Size mismatch (got ${part.length()})")
      if (!part.renameTo(t.dest)) { t.dest.delete(); if (!part.renameTo(t.dest)) throw IOException("Cannot move ${part.name}") }
    } catch (e: CancellationException) {
      call.cancel(); part.delete(); throw e
    } catch (e: IOException) {
      part.delete(); throw e
    }
  }
}

fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

fun sha1Of(f: File): String {
  val md = MessageDigest.getInstance("SHA-1")
  f.inputStream().use { s -> val b = ByteArray(64 * 1024); while (true) { val n = s.read(b); if (n < 0) break; md.update(b, 0, n) } }
  return md.digest().toHex()
}
