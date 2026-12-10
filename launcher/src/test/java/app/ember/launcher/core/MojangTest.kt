package app.ember.launcher.core

import app.ember.launcher.core.mojang.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class MojangTest {
  private fun parse(s: String) = AppJson.decodeFromString(VersionJson.serializer(), s)

  @Test fun mavenPathHandlesClassifierAndExtension() {
    assertEquals("com/mojang/brigadier/1.1.8/brigadier-1.1.8.jar", Libraries.mavenPath("com.mojang:brigadier:1.1.8"))
    assertEquals("a/b/c/1.0/c-1.0-natives-linux.jar", Libraries.mavenPath("a.b:c:1.0:natives-linux"))
    assertEquals("a/b/1.0/b-1.0.zip", Libraries.mavenPath("a:b:1.0@zip"))
  }

  @Test fun rulesLastMatchWinsAndFeaturesAreChecked() {
    val allowLinux = listOf(Rule("allow", OsRule(name = "linux")))
    val notOsx = listOf(Rule("allow"), Rule("disallow", OsRule(name = "linux")))
    assertTrue(Rules.allowed(null))
    assertTrue(Rules.allowed(allowLinux))
    assertFalse(Rules.allowed(listOf(Rule("allow", OsRule(name = "osx")))))
    assertFalse(Rules.allowed(notOsx))
    val demo = listOf(Rule("allow", features = mapOf("is_demo_user" to true)))
    assertFalse(Rules.allowed(demo, emptySet()))
    assertTrue(Rules.allowed(demo, setOf("is_demo_user")))
  }

  @Test fun librariesDropDesktopLwjglAndNativesAndOtherOs() {
    val libs = Libraries.resolve(parse(Fixtures.modernVersion)).map { it.name }
    assertEquals(listOf("com.mojang:brigadier:1.1.8", "org.apache.logging.log4j:log4j-core:2.19.0"), libs)
    val legacy = Libraries.resolve(parse(Fixtures.legacyVersion)).map { it.name }
    assertEquals(listOf("net.sf.jopt-simple:jopt-simple:4.6"), legacy)
  }

  @Test fun loaderProfileMergesOverVanilla() {
    val merged = parse(Fixtures.fabricProfile).mergeOver(parse(Fixtures.modernVersion))
    assertEquals("net.fabricmc.loader.impl.launch.knot.KnotClient", merged.mainClass)
    assertEquals("fabric-loader-0.16.9-1.20.1", merged.id)
    assertEquals(17, merged.javaVersion?.majorVersion)
    assertNotNull(merged.downloads?.get("client"))
    val libs = Libraries.resolve(merged)
    // child's newer log4j wins, parent's older one is dropped; loader jar is resolved from its maven repo (no `downloads`)
    assertEquals(listOf("org.apache.logging.log4j:log4j-core:2.99.0"), libs.filter { it.name.contains("log4j") }.map { it.name })
    val loader = libs.first { it.name.startsWith("net.fabricmc:fabric-loader") }
    assertEquals("https://maven.fabricmc.net/net/fabricmc/fabric-loader/0.16.9/fabric-loader-0.16.9.jar", loader.url)
  }

  private fun ctx(w: Int = 0, h: Int = 0) = LaunchContext(
    playerName = "Steve", uuid = "u-u-i-d", accessToken = "SECRET", versionName = "1.20.1", versionType = "release",
    gameDir = "/g", assetsRoot = "/a", assetsIndexName = "5", librariesRoot = "/l", nativesDir = "/n", classpath = "/l/a.jar:/c.jar", width = w, height = h,
  )

  @Test fun modernArgsFilterByRulesAndSubstitute() {
    val v = parse(Fixtures.modernVersion)
    val jvm = LaunchArgs.jvm(v, ctx())
    assertEquals(listOf("-Djava.library.path=/n", "-cp", "/l/a.jar:/c.jar"), jvm) // osx/windows entries rejected
    val game = LaunchArgs.game(v, ctx())
    assertEquals(listOf("--username", "Steve", "--version", "1.20.1", "--accessToken", "SECRET"), game) // no demo, no resolution
    val sized = LaunchArgs.game(v, ctx(1280, 720))
    assertEquals(listOf("--width", "1280", "--height", "720"), sized.takeLast(4))
  }

  @Test fun legacyArgsUseMinecraftArgumentsAndDefaultJvmArgs() {
    val v = parse(Fixtures.legacyVersion)
    val game = LaunchArgs.game(v, ctx())
    assertEquals(listOf("--username", "Steve"), game.take(2))
    assertTrue(game.containsAll(listOf("--gameDir", "/g", "--assetIndex", "5", "--userType", "msa")))
    val jvm = LaunchArgs.jvm(v, ctx())
    assertTrue(jvm.contains("-cp") && jvm.contains("/l/a.jar:/c.jar") && jvm.contains("-Djava.library.path=/n"))
  }

  @Test fun unknownPlaceholdersAreLeftAlone() {
    assertEquals("\${nope}", LaunchArgs.substitute("\${nope}", ctx()))
  }

  @Test fun argumentSerializerRoundTrips() {
    val a = AppJson.decodeFromString(Arguments.serializer(), """{"game":["x",{"rules":[{"action":"allow"}],"value":["a","b"]}]}""")
    assertEquals(listOf("x"), a.game[0].values)
    assertEquals(listOf("a", "b"), a.game[1].values)
    val again = AppJson.decodeFromString(Arguments.serializer(), AppJson.encodeToString(Arguments.serializer(), a))
    assertEquals(a, again)
  }
}
