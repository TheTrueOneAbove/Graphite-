package app.ember.launcher.core

import app.ember.launcher.core.controls.GameKey
import app.ember.launcher.core.engine.*
import app.ember.launcher.core.runtime.JavaRuntimes
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A small tar writer, so the extractor is tested on archives we control byte for byte. */
private class TarBuilder {
  val out = ByteArrayOutputStream()

  fun file(name: String, data: ByteArray, mode: Int = 0b110_100_100) = entry(name, '0', data, mode)
  fun file(name: String, text: String, mode: Int = 0b110_100_100) = file(name, text.toByteArray(), mode)
  fun dir(name: String) = entry(name, '5', ByteArray(0), 0b111_101_101)
  fun symlink(name: String, target: String) = entry(name, '2', ByteArray(0), 0b111_111_111, link = target)

  fun entry(name: String, type: Char, data: ByteArray, mode: Int, link: String = ""): TarBuilder {
    if (name.length > 100) { // GNU long-name entry, as produced by GNU tar for deep JRE paths
      val n = (name + "\u0000").toByteArray()
      header("././@LongLink", 'L', n.size.toLong(), 0)
      out.write(n); pad(n.size)
    }
    header(name.take(100), type, data.size.toLong(), mode, link)
    out.write(data); pad(data.size)
    return this
  }

  private fun header(name: String, type: Char, size: Long, mode: Int, link: String = "") {
    val h = ByteArray(512)
    fun put(off: Int, s: String) = s.toByteArray().copyInto(h, off)
    put(0, name)
    put(100, "%07o\u0000".format(mode))
    put(108, "0000000\u0000"); put(116, "0000000\u0000")
    put(124, "%011o\u0000".format(size))
    put(136, "00000000000\u0000")
    h[156] = type.code.toByte()
    put(157, link)
    put(257, "ustar\u000000")
    // checksum: sum of all bytes with the checksum field read as spaces
    for (i in 148 until 156) h[i] = ' '.code.toByte()
    put(148, "%06o\u0000 ".format(h.sumOf { it.toInt() and 0xff }))
    out.write(h)
  }

  private fun pad(n: Int) { out.write(ByteArray((512 - n % 512) % 512)) }

  fun tar(): ByteArray = out.toByteArray() + ByteArray(1024)
  fun tarXz(): ByteArray = ByteArrayOutputStream().also { b -> XZOutputStream(b, LZMA2Options(1)).use { it.write(tar()) } }.toByteArray()
}

class EngineTest {
  @get:Rule val tmp = TemporaryFolder()

  // ---- tar.xz

  @Test fun `extracts files, directories, long names, symlinks and the executable bit`() {
    val longPath = "a/" + "d".repeat(60) + "/" + "e".repeat(60) + "/file.txt"
    val xz = TarBuilder().dir("lib/").file("lib/hello.txt", "hi").file("bin/java", "#!", mode = 0b111_101_101)
      .file(longPath, "deep").symlink("lib/link.txt", "hello.txt").tarXz()
    val dest = tmp.newFolder("out")
    val n = TarXz.extract(xz.inputStream(), dest)
    assertEquals(3, n)
    assertEquals("hi", File(dest, "lib/hello.txt").readText())
    assertEquals("deep", File(dest, longPath).readText())
    assertTrue(File(dest, "bin/java").canExecute())
    assertFalse(File(dest, "lib/hello.txt").canExecute())
    assertEquals("hi", File(dest, "lib/link.txt").readText()) // the symlink resolves
  }

  @Test fun `refuses entries that escape the destination`() {
    val xz = TarBuilder().file("../evil.txt", "x").tarXz()
    val dest = tmp.newFolder("out2")
    assertThrows(IOException::class.java) { TarXz.extract(xz.inputStream(), dest) }
    assertFalse(File(dest.parentFile, "evil.txt").exists())
  }

  @Test fun `skips symlinks that point outside or are absolute`() {
    val xz = TarBuilder().symlink("a", "/etc/passwd").symlink("b", "../../x").file("ok.txt", "1").tarXz()
    val dest = tmp.newFolder("out3")
    TarXz.extract(xz.inputStream(), dest)
    assertFalse(File(dest, "a").exists() || java.nio.file.Files.isSymbolicLink(File(dest, "a").toPath()))
    assertFalse(java.nio.file.Files.isSymbolicLink(File(dest, "b").toPath()))
    assertTrue(File(dest, "ok.txt").isFile)
  }

  @Test fun `a truncated archive is an error, not a silent partial install`() {
    val xz = TarBuilder().file("big.bin", ByteArray(5000) { 1 }).tarXz()
    assertThrows(IOException::class.java) { TarXz.extract(xz.copyOf(xz.size / 2).inputStream(), tmp.newFolder("t")) }
  }

  // ---- runtime installer

  private fun packs(major: String, layout: String, arch: String = "aarch64"): Pair<ByteArray, ByteArray> {
    val universal = TarBuilder().file("release", "JAVA_VERSION=\"$major\"\nOS_ARCH=\"$arch\"\n").file("lib/rt.txt", "classes").tarXz()
    val bins = TarBuilder().file("$layout/server/libjvm.so", "jvm").file("$layout/libfreetype.so.6", "ft").file("$layout/jli/libjli.so", "jli").tarXz()
    return universal to bins
  }

  private fun dirs() = LauncherDirs(tmp.newFolder("root"), tmp.newFolder("runtimes"))

  @Test fun `installs a Java 17 runtime into jre17 and swaps in the app's freetype`() {
    val d = dirs()
    val (u, b) = packs("17.0.13", "lib")
    val r = RuntimeInstaller(d).install({}, "jre-new", { u.inputStream() }, { b.inputStream() })
    assertEquals(17, r.major)
    assertEquals(File(d.runtimes, "jre17"), r.dir)
    assertTrue(File(r.dir, "lib/server/libjvm.so").isFile)
    assertTrue(File(r.dir, "lib/libfreetype.so").isFile)
    assertTrue(JavaRuntimes.isInstalled(d, 17))
    assertEquals(emptyList<String>(), d.runtimes.list()!!.filter { it.startsWith("staging") }) // no leftovers
  }

  @Test fun `Java 8 keeps its libraries under lib-aarch64 and still counts as installed`() {
    val d = dirs()
    val (u, b) = packs("1.8.0_432", "lib/aarch64")
    RuntimeInstaller(d).install({}, "jre", { u.inputStream() }, { b.inputStream() })
    assertTrue(JavaRuntimes.isInstalled(d, 8))
    val layout = JvmCommand.layout(JavaRuntimes.dir(d, 8))
    assertTrue(layout.libDir.endsWith("/lib/aarch64"))
    assertTrue(layout.jvmDir.endsWith("/lib/aarch64/server"))
  }

  @Test fun `a failed install leaves the previous runtime untouched`() {
    val d = dirs()
    val (u, b) = packs("17.0.1", "lib")
    RuntimeInstaller(d).install({}, "x", { u.inputStream() }, { b.inputStream() })
    val broken = TarBuilder().file("release", "JAVA_VERSION=\"17.0.2\"\nOS_ARCH=\"aarch64\"\n").tarXz() // no libjvm
    assertThrows(IOException::class.java) { RuntimeInstaller(d).install({}, "x", { broken.inputStream() }, { broken.inputStream() }) }
    assertTrue(JavaRuntimes.isInstalled(d, 17))
  }

  @Test fun `reads runtimes out of a PojavLauncher style apk`() {
    val d = dirs()
    val apk = tmp.newFile("pojav.apk")
    ZipOutputStream(apk.outputStream()).use { z ->
      fun add(name: String, data: ByteArray) { z.putNextEntry(ZipEntry(name)); z.write(data); z.closeEntry() }
      val (u8, b8) = packs("1.8.0_1", "lib/aarch64"); val (u17, b17) = packs("17.0.1", "lib")
      add("assets/components/jre/universal.tar.xz", u8); add("assets/components/jre/bin-arm64.tar.xz", b8)
      add("assets/components/jre-new/universal.tar.xz", u17); add("assets/components/jre-new/bin-arm64.tar.xz", b17)
      add("assets/components/jre-new/bin-x86.tar.xz", b17); add("classes.dex", ByteArray(10))
    }
    val installed = RuntimeInstaller(d).installFromApk(apk)
    assertEquals(setOf(8, 17), installed.map { it.major }.toSet())
    assertThrows(IOException::class.java) { RuntimeInstaller(d).installFromApk(tmp.newFile("empty.apk").also { f -> ZipOutputStream(f.outputStream()).use { it.putNextEntry(ZipEntry("x")); it.closeEntry() } }) }
  }

  @Test fun `parses java version strings`() {
    assertEquals(8, RuntimeInstaller.parseMajor("1.8.0_432"))
    assertEquals(17, RuntimeInstaller.parseMajor("17.0.13"))
    assertEquals(21, RuntimeInstaller.parseMajor("21"))
    assertNull(RuntimeInstaller.parseMajor("garbage"))
  }

  // ---- JVM command

  private val paths = EnginePaths(
    nativeLibDir = "/data/app/lib/arm64", cacheDir = "/data/cache", homeDir = "/data/home", glfwJar = "/data/files/glfw.jar",
    resolvConf = "/data/files/resolv.conf", androidRelease = "14", timezone = "Europe/Paris", language = "en", cores = 8,
    windowWidth = 2400, windowHeight = 1080,
  )
  private val spec = GameSpec(
    title = "1.21.1", javaHome = "/rt/jre21", javaMajor = 21, gameDir = "/g",
    jvmArgs = listOf("-Xms512M", "-Xmx3072M", "-XX:+UseSerialGC", "-Duser.home=/custom", "-Dorg.lwjgl.opengl.libname=stale.so", "-cp", "/libs/a.jar:/libs/b.jar"),
    mainClass = "net.minecraft.client.main.Main", gameArgs = listOf("--username", "Steve", "--accessToken", "tok-secret-123"),
    env = mapOf("POJAV_RENDERER" to "opengles2", "LIBGL_ES" to "2"), glLib = "libgl4es_114.so", secrets = listOf("tok-secret-123"),
  )

  @Test fun `class path starts with the GLFW jar and main class follows the options`() {
    val argv = JvmCommand.argv(spec, paths)
    assertEquals("java", argv.first())
    assertEquals("/data/files/glfw.jar:/libs/a.jar:/libs/b.jar", argv[argv.indexOf("-cp") + 1])
    val mainAt = argv.indexOf("net.minecraft.client.main.Main")
    assertTrue(argv.take(mainAt).drop(1).all { it.startsWith("-") || it.startsWith("/") })
    assertEquals(spec.gameArgs, argv.drop(mainAt + 1))
  }

  @Test fun `user options beat defaults but renderer and cpu options are always ours`() {
    val argv = JvmCommand.argv(spec, paths)
    assertEquals(1, argv.count { it.startsWith("-Duser.home=") })
    assertTrue("-Duser.home=/custom" in argv)
    assertEquals(listOf("-Dorg.lwjgl.opengl.libname=libgl4es_114.so"), argv.filter { it.startsWith("-Dorg.lwjgl.opengl.libname") })
    assertTrue("-XX:ActiveProcessorCount=8" in argv)
    assertTrue("-Dglfwstub.windowWidth=2400" in argv && "-Dglfwstub.windowHeight=1080" in argv)
    assertTrue("-Dos.version=Android-14" in argv)
    assertTrue("-Djdk.lang.Process.launchMechanism=FORK" in argv)
    assertTrue("-Dorg.lwjgl.freetype.libname=/data/app/lib/arm64/libfreetype.so" in argv)
  }

  @Test fun `a version without a class path option still gets one`() {
    val argv = JvmCommand.argv(spec.copy(jvmArgs = listOf("-Xmx1G")), paths)
    assertEquals("/data/files/glfw.jar", argv[argv.indexOf("-cp") + 1])
  }

  @Test fun `environment carries the renderer settings and a linker path with the JRE first`() {
    val layout = JvmCommand.JreLayout("/rt/jre21/lib", "/rt/jre21/lib/server")
    val ld = JvmCommand.ldLibraryPath(layout, paths.nativeLibDir)
    assertTrue(ld.startsWith("/rt/jre21/lib/jli:/rt/jre21/lib:"))
    assertTrue(ld.endsWith(":/data/app/lib/arm64"))
    val env = JvmCommand.env(spec, paths, ld)
    assertEquals("opengles2", env["POJAV_RENDERER"])
    assertEquals("/data/app/lib/arm64", env["POJAV_NATIVEDIR"])
    assertEquals("/rt/jre21", env["JAVA_HOME"])
    assertEquals(ld, env["LD_LIBRARY_PATH"])
  }

  @Test fun `the native bridge's unchecked variables always have a value`() {
    val bare = spec.copy(env = emptyMap())
    val env = JvmCommand.env(bare, paths, "ld")
    listOf("POJAV_RENDERER", "LIBGL_ES", "FORCE_VSYNC", "POJAV_NATIVEDIR", "TMPDIR").forEach { assertNotNull(it, env[it]) }
    assertEquals("3", JvmCommand.env(bare.copy(env = mapOf("LIBGL_ES" to "3")), paths, "ld")["LIBGL_ES"]) // renderer wins
  }

  @Test fun `extra library directories come last on the linker path`() {
    val layout = JvmCommand.JreLayout("/rt/lib", "/rt/lib/server")
    assertTrue(JvmCommand.ldLibraryPath(layout, "/native", listOf("/plugin/lib")).endsWith(":/native:/plugin/lib"))
  }

  @Test fun `keys map to GLFW codes`() {
    assertEquals(65, KeyMap.glfw(android.view.KeyEvent.KEYCODE_A)); assertEquals(90, KeyMap.glfw(android.view.KeyEvent.KEYCODE_Z))
    assertEquals(48, KeyMap.glfw(android.view.KeyEvent.KEYCODE_0)); assertEquals(290, KeyMap.glfw(android.view.KeyEvent.KEYCODE_F1))
    assertEquals(301, KeyMap.glfw(android.view.KeyEvent.KEYCODE_F12)); assertEquals(256, KeyMap.glfw(android.view.KeyEvent.KEYCODE_ESCAPE))
    assertEquals(259, KeyMap.glfw(android.view.KeyEvent.KEYCODE_DEL)); assertEquals(340, KeyMap.glfw(android.view.KeyEvent.KEYCODE_SHIFT_LEFT))
    assertEquals(0, KeyMap.glfw(android.view.KeyEvent.KEYCODE_VOLUME_UP))
  }

  @Test fun `logs lose tokens and ids before they are shown or shared`() {
    val jwt = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.abcdefghijk123"
    val out = LogRedactor.redact("args: --username Steve --accessToken $jwt --uuid 1234-5678\nXSTS $jwt end")
    assertFalse(out.contains("eyJ")); assertFalse(out.contains("1234-5678"))
    assertTrue(out.contains("--username Steve")) // the name is not a secret
    assertEquals("nothing to hide", LogRedactor.redact("nothing to hide"))
  }

  @Test fun `a plugin renderer's libraries are found in its own app`() {
    val plan = app.ember.launcher.core.runtime.LaunchPlan(21, File("/g"), listOf("-Xmx1G"), "Main", listOf("--accessToken", "tok-secret-123"), mapOf("POJAV_RENDERER" to "opengles3_mobileglues"), emptyList(), listOf("tok-secret-123"))
    val plugin = app.ember.launcher.core.runtime.Renderers.GL4ES.copy(glLib = "libmobileglues.so", dlopen = listOf("libhelper.so"), libDir = "/data/app/mg/lib/arm64")
    val spec = GameSpecs.from(plan, plugin, "Test", File("/rt/jre21"), queuedInput = false)
    assertEquals("/data/app/mg/lib/arm64/libmobileglues.so", spec.glLib)
    assertEquals(listOf("/data/app/mg/lib/arm64/libhelper.so"), spec.preload)
    assertEquals(listOf("/data/app/mg/lib/arm64"), spec.extraLibDirs)
    assertFalse(spec.queuedInput)
    assertEquals(listOf("tok-secret-123"), spec.secrets)
    val builtIn = GameSpecs.from(plan, app.ember.launcher.core.runtime.Renderers.GL4ES, "Test", File("/rt/jre21"), true)
    assertEquals("libgl4es_114.so", builtIn.glLib); assertTrue(builtIn.extraLibDirs.isEmpty())
  }

  @Test fun `the launch request survives the trip through a file`() {
    val back = app.ember.launcher.core.AppJson.decodeFromString(GameSpec.serializer(), app.ember.launcher.core.AppJson.encodeToString(GameSpec.serializer(), spec))
    assertEquals(spec, back)
  }

  @Test fun `redaction hides tokens but ignores trivially short values`() {
    assertEquals("--accessToken ***", JvmCommand.redact("--accessToken tok-secret-123", listOf("tok-secret-123")))
    assertEquals("a b c", JvmCommand.redact("a b c", listOf("b"))) // would otherwise mangle every "b"
  }

  // ---- input

  private class Recorder : InputSink {
    val events = mutableListOf<String>()
    override fun key(code: Int, down: Boolean) { events += "key$code${if (down) "+" else "-"}" }
    override fun mouse(button: Int, down: Boolean) { events += "m$button${if (down) "+" else "-"}" }
    override fun cursor(x: Float, y: Float) { events += "c(${x.toInt()},${y.toInt()})" }
    override fun scroll(dy: Double) { events += "s$dy" }
  }

  @Test fun `every control maps to an action`() {
    GameKey.entries.forEach { assertNotNull(it.action()) }
    assertEquals(InputAction.Key(Glfw.KEY_W), GameKey.W.action())
    assertEquals(InputAction.Mouse(Glfw.MOUSE_RIGHT), GameKey.USE.action())
    assertEquals(InputAction.Wheel(-1), GameKey.SLOT_NEXT.action())
  }

  @Test fun `a wheel control scrolls once on press and not on release`() {
    val r = Recorder()
    r.press(InputAction.Wheel(+1), true); r.press(InputAction.Wheel(+1), false)
    assertEquals(listOf("s1.0"), r.events)
  }

  @Test fun `in a menu the cursor follows the finger and a touch holds the left button`() {
    val r = Recorder(); val t = TouchProcessor(r)
    t.down(1, 100f, 200f, 0); t.move(1, 120f, 210f, 50); t.up(1, 100)
    assertEquals(listOf("c(100,200)", "m0+", "c(120,210)", "m0-"), r.events)
  }

  @Test fun `in game a quick tap attacks and a drag only looks around`() {
    val r = Recorder(); val t = TouchProcessor(r, sensitivity = 1f); t.grabbed = true; t.centreCursor(1000, 500)
    r.events.clear()
    t.down(1, 300f, 300f, 0); t.up(1, 100)
    assertEquals(listOf("m0+", "m0-"), r.events)

    r.events.clear()
    t.down(2, 300f, 300f, 1000); t.move(2, 340f, 300f, 1020); t.up(2, 1040)
    assertEquals(listOf("c(540,250)"), r.events) // 500 + 40 dx; the drag is not a click
  }

  @Test fun `holding still in game holds the attack button until release`() {
    val r = Recorder(); val t = TouchProcessor(r); t.grabbed = true
    t.down(1, 300f, 300f, 0); t.tick(200); assertTrue(r.events.isEmpty())
    t.tick(400); assertEquals(listOf("m0+"), r.events)
    t.up(1, 900); assertEquals(listOf("m0+", "m0-"), r.events)
  }

  @Test fun `a slow tap is not a click and the game grabbing mid-touch lets go cleanly`() {
    val r = Recorder(); val t = TouchProcessor(r, longPressMs = 10_000); t.grabbed = true
    t.down(1, 10f, 10f, 0); t.up(1, 600)
    assertTrue(r.events.isEmpty())

    r.events.clear(); t.grabbed = false
    t.down(2, 50f, 60f, 0)          // menu: left button down
    t.grabbed = true                // the game grabs the cursor while the finger is still down
    assertEquals("m0-", r.events.last())
    t.up(2, 10); assertEquals("m0-", r.events.last()) // and lifting afterwards sends nothing more
    assertEquals(1, r.events.count { it == "m0-" })
  }
}
