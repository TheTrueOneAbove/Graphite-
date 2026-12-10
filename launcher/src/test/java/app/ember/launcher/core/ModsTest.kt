package app.ember.launcher.core

import app.ember.launcher.core.instance.GcPreset
import app.ember.launcher.core.instance.Instance
import app.ember.launcher.core.loader.LoaderType
import app.ember.launcher.core.mods.DistantHorizons
import app.ember.launcher.core.mods.DistantHorizons.Level
import app.ember.launcher.core.mods.ModIndex
import app.ember.launcher.core.mods.ModrinthService
import app.ember.launcher.core.net.Downloader
import app.ember.launcher.core.runtime.Availability
import app.ember.launcher.core.runtime.Renderers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.URLDecoder

class ModsTest {
  @get:Rule val tmp = TemporaryFolder()

  private val cdn = "https://cdn.modrinth.com/data/uCdwusMi/versions"

  /** Same field layout as a live /v2/project/{id}/version response. */
  private fun version(id: String, project: String, type: String, file: String, bytes: ByteArray, deps: String = "[]", host: String = cdn, loaders: String = """["fabric","forge"]""") = """
    {"id":"$id","project_id":"$project","name":"n $id","version_number":"v-$id","version_type":"$type","loaders":$loaders,
     "game_versions":["1.20.1"],"dependencies":$deps,"downloads":5,"featured":true,"status":"listed",
     "files":[{"hashes":{"sha512":"00","sha1":"${sha1(bytes)}"},"url":"$host/$id/$file","filename":"$file","primary":true,"size":${bytes.size}}]}
  """.trimIndent()

  private fun service(http: FakeHttp) = ModrinthService(http.client())

  private val dhJar = ByteArray(2048) { it.toByte() }

  @Test fun prefersNewestReleaseOverNewerBeta() = runBlocking {
    val http = FakeHttp().on("project/distanthorizons/version", body = "[" + listOf(
      version("beta1", "uCdwusMi", "beta", "dh-beta.jar", dhJar),
      version("rel1", "uCdwusMi", "release", "dh-3.4.1.jar", dhJar),
      version("rel0", "uCdwusMi", "release", "dh-3.4.0.jar", dhJar),
    ).joinToString(",") + "]")
    val v = service(http).latest("distanthorizons", "1.20.1", LoaderType.FABRIC)!!
    assertEquals("rel1", v.id)
    // query carries loader + game version filters as JSON arrays
    val q = URLDecoder.decode(http.requests.first().first, "UTF-8")
    assertTrue(q, """loaders=["fabric"]""" in q && """game_versions=["1.20.1"]""" in q)
  }

  @Test fun noLoaderMeansNoMods() = runBlocking {
    val http = FakeHttp()
    assertNull(service(http).latest("distanthorizons", "1.20.1", LoaderType.NONE))
    assertTrue(service(http).search("dh", "1.20.1", LoaderType.NONE).isEmpty())
    assertTrue(http.requests.isEmpty())
  }

  @Test fun quiltAlsoAcceptsFabricBuilds() = runBlocking {
    val http = FakeHttp().on("project/x/version", body = "[]")
    service(http).latest("x", "1.20.1", LoaderType.QUILT)
    assertTrue(URLDecoder.decode(http.requests.first().first, "UTF-8").contains("""["quilt","fabric"]"""))
  }

  @Test fun planAddsRequiredDependenciesOnly() = runBlocking {
    val api = ByteArray(100) { 7 }
    val deps = """[{"project_id":"P-api","dependency_type":"required"},{"project_id":"P-opt","dependency_type":"optional"},{"project_id":"P-emb","dependency_type":"embedded"}]"""
    val http = FakeHttp()
      .on("project/main/version", body = "[" + version("m1", "main", "release", "main.jar", dhJar, deps) + "]")
      .on("project/P-api/version", body = "[" + version("a1", "P-api", "release", "fabric-api.jar", api) + "]")
    val plan = service(http).plan("main", "1.20.1", LoaderType.FABRIC)!!
    assertEquals(listOf("main", "P-api"), plan.items.map { it.projectId })
    assertEquals(dhJar.size + api.size.toLong(), plan.totalBytes)
    assertFalse(http.requests.any { "P-opt" in it.first || "P-emb" in it.first })
  }

  @Test fun pinnedDependencyVersionIsFetchedById() = runBlocking {
    val dep = ByteArray(10) { 1 }
    val http = FakeHttp()
      .on("project/main/version", body = "[" + version("m1", "main", "release", "main.jar", dhJar, """[{"version_id":"pinned","project_id":"P-lib","dependency_type":"required"}]""") + "]")
      .on("/version/pinned", body = version("pinned", "P-lib", "release", "lib.jar", dep))
    assertEquals(listOf("main", "P-lib"), service(http).plan("main", "1.20.1", LoaderType.FABRIC)!!.items.map { it.projectId })
  }

  @Test fun missingRequiredDependencyFailsThePlan() {
    val http = FakeHttp()
      .on("project/main/version", body = "[" + version("m1", "main", "release", "main.jar", dhJar, """[{"project_id":"P-gone","dependency_type":"required"}]""") + "]")
      .on("project/P-gone/version", body = "[]")
    val e = runCatching { runBlocking { service(http).plan("main", "1.20.1", LoaderType.FABRIC) } }.exceptionOrNull()
    assertTrue(e?.message, e?.message?.contains("P-gone") == true)
  }

  @Test fun noCompatibleBuildIsNull() = runBlocking {
    assertNull(service(FakeHttp().on("project/main/version", body = "[]")).plan("main", "1.20.1", LoaderType.FABRIC))
  }

  @Test fun filesFromOtherHostsAndNonJarsAreIgnored() = runBlocking {
    val http = FakeHttp().on("project/evil/version", body = "[" + listOf(
      version("e1", "evil", "release", "evil.jar", dhJar, host = "https://evil.example.com/x"),
      version("e2", "evil", "release", "http.jar", dhJar, host = "http://cdn.modrinth.com/x"),
      version("e3", "evil", "release", "pack.zip", dhJar),
    ).joinToString(",") + "]")
    assertNull(service(http).latest("evil", "1.20.1", LoaderType.FABRIC))
  }

  @Test fun safeNameCannotEscapeTheModsFolder() {
    assertEquals("evil.jar", ModrinthService.safeName("../../evil.jar"))
    assertEquals("a.jar", ModrinthService.safeName("C:\\x\\a.jar"))
    assertEquals("mod.jar", ModrinthService.safeName("///"))
    assertEquals("a_b.jar", ModrinthService.safeName("a\u0000b.jar"))
  }

  @Test fun installVerifiesHashAndReplacesTheOldJar() = runBlocking {
    val mods = tmp.newFolder("mods")
    val index = ModIndex(File(tmp.root, "ember-mods.json"))
    File(mods, "dh-3.4.0.jar").writeBytes(byteArrayOf(1))
    index.record("uCdwusMi", "dh-3.4.0.jar", mods)

    val http = FakeHttp()
      .on("project/distanthorizons/version", body = "[" + version("rel1", "uCdwusMi", "release", "dh-3.4.1.jar", dhJar) + "]")
      .bytes("rel1/dh-3.4.1.jar", dhJar)
    val svc = service(http)
    val plan = svc.plan("distanthorizons", "1.20.1", LoaderType.FABRIC)!!
    svc.install(plan, mods, index, Downloader(http.client(), concurrency = 2, retries = 1)) {}

    assertTrue(File(mods, "dh-3.4.1.jar").readBytes().contentEquals(dhJar))
    assertFalse("old build must be removed so the mod isn't loaded twice", File(mods, "dh-3.4.0.jar").exists())
    assertEquals(mapOf("uCdwusMi" to "dh-3.4.1.jar"), index.installed(mods))
  }

  @Test fun corruptDownloadIsRejected() {
    val mods = tmp.newFolder("mods2")
    val http = FakeHttp()
      .on("project/m/version", body = "[" + version("c1", "m", "release", "m.jar", dhJar) + "]")
      .bytes("c1/m.jar", ByteArray(dhJar.size) { 9 }) // right size, wrong hash
    val svc = service(http)
    val failed = runCatching {
      runBlocking {
        val plan = svc.plan("m", "1.20.1", LoaderType.FABRIC)!!
        svc.install(plan, mods, ModIndex(File(tmp.root, "i2.json")), Downloader(http.client(), 1, 1)) {}
      }
    }.isFailure
    assertTrue(failed)
    assertFalse(File(mods, "m.jar").exists())
  }

  @Test fun searchFiltersByVersionAndLoader() = runBlocking {
    val http = FakeHttp().on("/search", body = """{"hits":[{"project_id":"uCdwusMi","slug":"distanthorizons","title":"Distant Horizons","description":"LODs","downloads":39300000,"author":"jeseibel","icon_url":null,"categories":["fabric"]}],"offset":0,"limit":20,"total_hits":1}""")
    val hits = service(http).search("distant", "1.20.1", LoaderType.FABRIC)
    assertEquals("distanthorizons", hits.single().slug)
    val q = URLDecoder.decode(http.requests.single().first, "UTF-8")
    assertTrue(q, """[["project_type:mod"],["versions:1.20.1"],["categories:fabric"]]""" in q)
  }

  // ---- Distant Horizons rules

  private fun inst(loader: LoaderType = LoaderType.FABRIC, renderer: String = "mobileglues", mem: Int = 6144) =
    Instance(name = "t", mcVersion = "1.20.1", loader = loader, versionId = "v", rendererId = renderer, memoryMb = mem)

  private fun levels(i: Instance, r: app.ember.launcher.core.runtime.Renderer, ram: Long = 12288) = DistantHorizons.check(i, r, ram).map { it.level }

  @Test fun gl4esCannotRunDistantHorizons() {
    val notes = DistantHorizons.check(inst(renderer = "gl4es"), Renderers.GL4ES, 12288)
    assertTrue(notes.any { it.level == Level.BLOCK && "2.1" in it.text })
    assertFalse(DistantHorizons.ok(notes))
  }

  @Test fun mobileGluesAndZinkMeetTheOpenGlMinimum() {
    assertTrue(DistantHorizons.ok(DistantHorizons.check(inst(), Renderers.MOBILEGLUES, 12288)))
    assertTrue(DistantHorizons.ok(DistantHorizons.check(inst(renderer = "zink"), Renderers.ZINK, 12288)))
    assertTrue(Level.BLOCK !in levels(inst(), Renderers.MOBILEGLUES))
  }

  @Test fun zinkIsAllowedButFlaggedBecauseItsGlLevelIsAnOverride() {
    val notes = DistantHorizons.check(inst(renderer = "zink"), Renderers.ZINK, 12288)
    assertTrue(notes.any { it.level == Level.WARN && "override" in it.text })
    assertTrue(DistantHorizons.ok(notes))
  }

  @Test fun unknownPluginRendererWarnsInsteadOfBlocking() {
    val plugin = Renderers.GL4ES.copy(id = "plugin:x:y", name = "Other", glVersion = null)
    val l = levels(inst(renderer = plugin.id), plugin)
    assertTrue(Level.WARN in l && Level.BLOCK !in l)
  }

  @Test fun loaderRules() {
    assertTrue(Level.BLOCK in levels(inst(LoaderType.NONE), Renderers.ZINK))
    assertTrue(Level.WARN in levels(inst(LoaderType.QUILT), Renderers.ZINK))
    assertTrue(levels(inst(LoaderType.FABRIC), Renderers.MOBILEGLUES).none { it == Level.WARN || it == Level.BLOCK })
  }

  @Test fun lowMemoryWarns() {
    assertTrue(Level.WARN in levels(inst(mem = 2048), Renderers.ZINK))
    assertTrue(Level.WARN in levels(inst(), Renderers.ZINK, ram = 4096)) // device can only give ~3 GB
  }

  @Test fun recommendFixesRendererMemoryAndCollector() {
    val renderers = listOf(Renderers.GL4ES to Availability.Ready, Renderers.MOBILEGLUES to Availability.Ready, Renderers.ZINK to Availability.Ready)
    val fixed = DistantHorizons.recommend(inst(renderer = "gl4es", mem = 2048).copy(gc = GcPreset.SERIAL), renderers, 12288)
    assertEquals("mobileglues", fixed.rendererId)
    assertEquals(6144, fixed.memoryMb)
    assertEquals(GcPreset.G1, fixed.gc)
  }

  @Test fun recommendNeverExceedsWhatTheDeviceCanGive() {
    val fixed = DistantHorizons.recommend(inst(mem = 2048), listOf(Renderers.ZINK to Availability.Ready), 6144)
    assertEquals(4608, fixed.memoryMb) // 3/4 of 6 GB, rounded to 256 MB
  }

  @Test fun recommendKeepsAWorkingRendererAndFallsBackToZinkWhenMobileGluesIsMissing() {
    val keep = DistantHorizons.recommend(inst(renderer = "zink"), listOf(Renderers.MOBILEGLUES to Availability.Ready, Renderers.ZINK to Availability.Ready), 12288)
    assertEquals("zink", keep.rendererId)
    val noMg = DistantHorizons.recommend(inst(renderer = "gl4es"), listOf(Renderers.GL4ES to Availability.Ready, Renderers.MOBILEGLUES to Availability.Missing("x"), Renderers.ZINK to Availability.Ready), 12288)
    assertEquals("zink", noMg.rendererId)
  }
}
