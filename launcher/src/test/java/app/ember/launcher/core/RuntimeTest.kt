package app.ember.launcher.core

import app.ember.launcher.core.auth.Account
import app.ember.launcher.core.files.*
import app.ember.launcher.core.instance.*
import app.ember.launcher.core.mojang.*
import app.ember.launcher.core.runtime.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException

class RuntimeTest {
  @get:Rule val tmp = TemporaryFolder()
  private val dirs get() = LauncherDirs(File(tmp.root, "root"), File(tmp.root, "rt"))

  private fun installed(json: String = Fixtures.modernVersion): InstalledVersion {
    val v = AppJson.decodeFromString(VersionJson.serializer(), json)
    return InstalledVersion(v, v.id, File("/c/client.jar"), listOf(File("/l/a.jar")), "5", File("/assets/log.xml"))
  }
  private val acc = Account("u-u", "Steve", "r", "TOKEN123", 0, xuid = "2535")
  private val inst = Instance(id = "i1", name = "t", mcVersion = "1.20.1", versionId = "1.20.1", memoryMb = 4096, width = 800, height = 480, env = mapOf("X" to "1"), jvmArgs = " -Dfoo=bar  -Dbaz ")

  @Test fun planBuildsMemoryClasspathLoggingAndEnv() {
    val plan = LaunchPlanner(dirs, "1.0").plan(inst, installed(), acc, Renderers.ZINK, mapOf("EXTRA" to "y"), runtimeJars = listOf(File("/rt/lwjgl.jar")))
    assertEquals("net.minecraft.client.main.Main", plan.mainClass)
    assertEquals(listOf("-Xms512M", "-Xmx4096M"), plan.jvmArgs.take(2))
    assertTrue(plan.jvmArgs.contains("-XX:+UseSerialGC"))
    assertTrue(plan.jvmArgs.contains("-Dlog4j.configurationFile=/assets/log.xml"))
    assertEquals(listOf("-Dfoo=bar", "-Dbaz"), plan.jvmArgs.takeLast(2))
    assertEquals("/l/a.jar:/rt/lwjgl.jar:/c/client.jar", plan.jvmArgs[plan.jvmArgs.indexOf("-cp") + 1]) // client jar last
    assertEquals(17, plan.javaMajor)
    assertEquals(listOf("--width", "800", "--height", "480"), plan.gameArgs.takeLast(4))
    assertEquals("vulkan_zink", plan.env["POJAV_RENDERER"]); assertEquals("zink", plan.env["GALLIUM_DRIVER"])
    assertEquals("y", plan.env["EXTRA"]); assertEquals("1", plan.env["X"])
    assertEquals(dirs.gameDir("i1"), plan.workDir)
  }

  @Test fun memoryIsClampedToThreeQuartersOfDeviceRam() {
    val plan = LaunchPlanner(dirs, "1").plan(inst, installed(), acc, Renderers.GL4ES, deviceRamMb = 2000)
    assertTrue(plan.jvmArgs.contains("-Xmx1500M"))
  }

  @Test fun redactedCommandNeverContainsTheToken() {
    val plan = LaunchPlanner(dirs, "1").plan(inst, installed(), acc, Renderers.GL4ES)
    assertTrue(plan.argv.contains("TOKEN123"))
    assertFalse(plan.redacted().contains("TOKEN123")); assertTrue(plan.redacted().contains("***"))
  }

  @Test fun javaPickRoundsUpToKnownRuntime() {
    assertEquals(17, JavaRuntimes.pick(16)); assertEquals(8, JavaRuntimes.pick(8)); assertEquals(21, JavaRuntimes.pick(21)); assertEquals(30, JavaRuntimes.pick(30))
    assertEquals(8, JavaRuntimes.requiredMajor(installed(Fixtures.legacyVersion)))
  }

  @Test fun readinessNamesTheFirstThingMissing() {
    val plan = LaunchPlanner(dirs, "1").plan(inst, installed(), acc, Renderers.GL4ES)
    assertEquals(Readiness.MissingEngine, EngineLocator.readiness(dirs, plan, engineAvailable = false))
    assertEquals(Readiness.MissingRuntime(plan.javaMajor), EngineLocator.readiness(dirs, plan, engineAvailable = true))
  }

  // -- renderers
  @Test fun vulkanAndMobileGluesAreGatedByDeviceCaps() {
    val none = DeviceCaps(0, 0x30002); val vk11 = DeviceCaps(DeviceCaps.VK_1_1, 0x30002); val gles2 = DeviceCaps(0, 0x20000)
    assertTrue(Renderers.availability(Renderers.ZINK, none) is Availability.Unsupported)
    assertEquals(Availability.Ready, Renderers.availability(Renderers.ZINK, vk11))
    assertTrue(Renderers.availability(Renderers.MOBILEGLUES, vk11) is Availability.Missing) // placeholder until the plugin is installed
    val mg = Renderers.MOBILEGLUES.copy(needsPlugin = false)
    assertTrue(Renderers.availability(mg, gles2) is Availability.Unsupported)
    assertEquals(Availability.Ready, Renderers.availability(mg, vk11))
  }

  @Test fun legacyPluginMetaDataIsParsed() {
    val r = RendererPlugins.parseLegacy(
      "com.fcl.plugin.mobileglues", "/data/app/lib", "opengles3:libmobileglues.so:libmobileglues.so", "MobileGlues",
      "LIBGL_ES=3:LIBGL_EGL=libmobileglues.so:POJAV_RENDERER=opengles3_mobileglues:DLOPEN=liba.so,libb.so", "1.17", null,
    )!!
    assertEquals(Renderers.MOBILEGLUES_ID, r.id); assertEquals("opengles3_mobileglues", r.pojavId)
    assertEquals("libmobileglues.so", r.glLib); assertEquals("3", r.env["LIBGL_ES"])
    assertEquals(listOf("/data/app/lib/liba.so", "/data/app/lib/libb.so"), r.dlopen)
    assertTrue(Renderers.supportsVersion(r, "1.20.1")); assertFalse(Renderers.supportsVersion(r, "1.9"))
    assertNull(RendererPlugins.parseLegacy("p", "/n", "broken", "x", "", null, null))
  }

  @Test fun v2PluginJsonResolvesNativePathsAndEnv() {
    val json = """{"displayName":"Krypton","rendererId":"vulkan_krypton","rendererGLPath":"**|libkrypton.so","rendererEGLPath":"**|libegl.so",
      "dlopenLibPaths":["**|libvk.so"],"minMCVer":"1.16","maxMCVer":null,
      "env":[{"type":"NormalEnv","key":"A","value":"**|x"},{"type":"ToggleableEnv","key":"B","value":"1","toggle":false},
             {"type":"SelectableEnv","key":"C","items":{"defaultValue":"2","values":["1","2"]}},{"type":"CustomizableEnv","key":"D","defaultValue":""}]}"""
    val r = RendererPlugins.parseV2("pkg.krypton", "/nat", json)!!
    assertEquals("/nat/libkrypton.so", r.glLib); assertEquals(listOf("/nat/libvk.so"), r.dlopen)
    assertEquals(mapOf("A" to "/nat/x", "C" to "2"), r.env)
    assertEquals(Backend.VULKAN, r.backend); assertEquals("plugin:pkg.krypton:vulkan_krypton", r.id)
    assertNull(RendererPlugins.parseV2("p", "/n", "{oops"))
  }

  @Test fun installedPluginReplacesMobileGluesPlaceholder() {
    val plugin = RendererPlugins.parseLegacy("com.fcl.plugin.mobileglues", "/n", "a:libmobileglues.so:libmobileglues.so", "MobileGlues", "X=1", null, null)!!
    val all = Renderers.all(listOf(plugin))
    assertEquals(listOf("gl4es", "mobileglues", "zink"), all.map { it.id })
    assertEquals("/n", all[1].libDir)
  }

  @Test fun mobileGluesConfigIsWrittenWithTypedValues() {
    val i = inst.copy(rendererOptions = mapOf("enableANGLE" to "3", "enableExtGL43" to "1"))
    val env = MobileGluesConfig.write(File(tmp.root, "mg"), i)
    val text = File(env.getValue("MG_DIR_PATH"), "config.json").readText()
    assertTrue(text.contains("\"enableANGLE\":3")); assertTrue(text.contains("\"enableExtGL43\":true")); assertTrue(text.contains("\"enableExtComputeShader\":false"))
  }

  // -- instances + files
  @Test fun instancesPersistSortedAndDuplicate() {
    val d = dirs; val store = InstanceStore(d)
    val a = Instance(id = "a", name = "A", mcVersion = "1.20.1", versionId = "1.20.1", createdAtMs = 1)
    val b = Instance(id = "b", name = "B", mcVersion = "1.8.9", versionId = "1.8.9", createdAtMs = 2, lastPlayedMs = 10)
    store.save(a); store.save(b)
    assertEquals(listOf("b", "a"), store.list().map { it.id })
    val copy = store.duplicate(a)
    assertEquals("A copy", copy.name); assertNotEquals(a.id, copy.id)
    store.delete("a"); assertFalse(d.instanceDir("a").exists())
  }

  @Test fun modsToggleByRenamingAndImportsCannotEscape() {
    val game = tmp.newFolder("game"); val mods = File(game, "mods").apply { mkdirs() }
    File(mods, "sodium.jar").writeText("x")
    val e = InstanceFiles.list(game, Category.MODS).single()
    val off = InstanceFiles.setEnabled(e, false)
    assertEquals("sodium.jar.disabled", off.file.name); assertEquals("sodium.jar", off.name); assertFalse(off.enabled)
    assertTrue(InstanceFiles.setEnabled(off, true).file.name == "sodium.jar")

    val f = InstanceFiles.import(game, Category.MODS, "../../evil.jar", ByteArrayInputStream("m".toByteArray()))
    assertEquals(mods.canonicalFile, f.canonicalFile.parentFile); assertEquals("evil.jar", f.name)
    assertTrue(runCatching { InstanceFiles.import(game, Category.MODS, "..", ByteArrayInputStream(ByteArray(0))) }.exceptionOrNull() is IOException)
    File(game, "saves/World1").mkdirs()
    assertEquals(listOf("World1"), InstanceFiles.list(game, Category.WORLDS).map { it.name })
  }

  @Test fun controlLayoutEditsAndPersists() {
    val layout = app.ember.launcher.core.controls.ControlLayout.default()
    val moved = layout.with(layout.buttons.first().copy(x = 0.5f))
    assertEquals(0.5f, moved.buttons.first().x, 0f)
    assertEquals(layout.buttons.size - 1, layout.without("w").buttons.size)
    assertEquals("b1", app.ember.launcher.core.controls.ControlLayout("x", emptyList()).nextId())
    val store = app.ember.launcher.core.controls.ControlStore(File(tmp.root, "c/layout.json"))
    store.save(moved); assertEquals(moved, store.load())
    assertEquals(layout, app.ember.launcher.core.controls.ControlStore(File(tmp.root, "missing.json")).load())
  }
}
