package app.ember.launcher.core

import app.ember.launcher.core.mojang.*
import app.ember.launcher.core.net.DownloadTask
import app.ember.launcher.core.net.Downloader
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class DownloadAndInstallTest {
  @get:Rule val tmp = TemporaryFolder()

  @Test fun downloadsVerifiesAndSkipsExistingFiles() = runBlocking {
    val data = "hello".toByteArray()
    val http = FakeHttp().apply { bytes("/a", data) }
    val dest = File(tmp.root, "x/a.bin")
    val d = Downloader(http.client())
    val seen = mutableListOf<Float>()
    d.downloadAll(listOf(DownloadTask("https://t/a", dest, sha1(data), data.size.toLong()))) { seen += it.fraction }
    assertArrayEquals(data, dest.readBytes())
    assertEquals(1f, seen.last(), 0f)
    assertFalse(File(dest.path + ".part").exists())
    d.downloadAll(listOf(DownloadTask("https://t/a", dest, sha1(data), data.size.toLong())))
    assertEquals("second run must not hit the network", 1, http.requests.size)
  }

  @Test fun rejectsCorruptDownloadAndLeavesNoFile() {
    val http = FakeHttp().apply { bytes("/a", "tampered".toByteArray()) }
    val dest = File(tmp.root, "a.bin")
    val err = runCatching { runBlocking { Downloader(http.client(), retries = 2).downloadAll(listOf(DownloadTask("https://t/a", dest, sha1("hello".toByteArray())))) } }.exceptionOrNull()
    assertTrue(err is IOException && err.message!!.contains("SHA-1"))
    assertFalse(dest.exists()); assertFalse(File(dest.path + ".part").exists())
    assertEquals("retried once", 2, http.requests.size)
  }

  @Test fun fullInstallDownloadsEverythingAndResolvesClasspath() = runBlocking {
    val client = "CLIENTJAR".toByteArray(); val lib = "LIBJAR".toByteArray(); val logXml = "<xml/>".toByteArray(); val obj = "ASSET".toByteArray()
    val objHash = sha1(obj)
    val index = """{"objects":{"icons/a.png":{"hash":"$objHash","size":${obj.size}},"icons/b.png":{"hash":"$objHash","size":${obj.size}}}}""".toByteArray()
    val versionJson = Fixtures.modernVersion
      .replace("\"sha1\":\"cc\",\"size\":3", "\"sha1\":\"${sha1(client)}\",\"size\":${client.size}")
      .replace("\"sha1\":\"aa\",\"size\":10", "\"sha1\":\"${sha1(index)}\",\"size\":${index.size}")
      .replace("\"sha1\":\"dd\",\"size\":4", "\"sha1\":\"${sha1(logXml)}\",\"size\":${logXml.size}")
      .replace("\"sha1\":\"b1\",\"size\":10", "\"sha1\":\"${sha1(lib)}\",\"size\":${lib.size}")
      .replace("\"sha1\":\"b5\",\"size\":10", "\"sha1\":\"${sha1(lib)}\",\"size\":${lib.size}")
    val manifest = """{"latest":{"release":"1.20.1","snapshot":"1.20.1"},"versions":[{"id":"1.20.1","type":"release","url":"https://m.test/1.20.1.json","sha1":"${sha1(versionJson.toByteArray())}"}]}"""
    val http = FakeHttp().apply {
      on("version_manifest", body = manifest); on("1.20.1.json", body = versionJson)
      bytes("client.jar", client); bytes("brigadier", lib); bytes("x/l.jar", lib); bytes("log.xml", logXml)
      bytes("example.test/5.json", index); bytes("resources.test/", obj)
    }
    val dirs = LauncherDirs(File(tmp.root, "root"), File(tmp.root, "rt"))
    val http2 = http.client()
    val svc = VersionService(http2, dirs, Downloader(http2), manifestUrl = "https://m.test/version_manifest_v2.json", resourcesUrl = "https://resources.test/")
    var last: Float? = null
    val inst = svc.install("1.20.1", File(tmp.root, "game")) { last = it.fraction }

    assertEquals(1f, last!!, 0f)
    assertEquals(dirs.clientJar("1.20.1"), inst.clientJar)
    assertTrue(inst.clientJar.isFile)
    assertEquals(listOf("brigadier-1.1.8.jar", "log4j-core-2.19.0.jar"), inst.libraries.map { it.name })
    assertTrue(inst.libraries.all { it.isFile })
    assertTrue(dirs.assetObject(objHash).isFile)
    assertEquals("client-1.12.xml", inst.logConfig?.name)
    assertEquals(17, inst.version.javaVersion?.majorVersion)
    assertEquals("one asset object serves both names", 1, http.requests.count { it.first.contains("resources.test") })
  }

  @Test fun manifestFallsBackToCacheWhenOffline() = runBlocking {
    val manifest = """{"latest":{"release":"1","snapshot":"1"},"versions":[]}"""
    val http = FakeHttp().apply { on("manifest", body = manifest) }
    val dirs = LauncherDirs(File(tmp.root, "root"), File(tmp.root, "rt"))
    val c = http.client()
    VersionService(c, dirs, Downloader(c), "https://m.test/manifest.json").manifest()
    val offline = FakeHttp().apply { on("manifest", code = 500) }.client() // Http 500 -> getString throws IOException
    assertEquals("1", VersionService(offline, dirs, Downloader(offline), "https://m.test/manifest.json").manifest().latest.release)
  }
}
