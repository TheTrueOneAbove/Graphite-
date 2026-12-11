package app.ember.launcher.ui

import app.ember.launcher.core.instance.Instance
import app.ember.launcher.core.runtime.Availability
import app.ember.launcher.core.runtime.JavaRuntimes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadinessTest {
  private fun inst(mc: String = "1.21.4", javaMajor: Int = 0) = Instance(id = "i", name = "Survival", mcVersion = mc, versionId = mc, javaMajor = javaMajor)

  private fun checks(
    instance: Instance? = inst(), account: String? = "Steve", engine: Boolean = true, java: List<Int> = listOf(21),
    renderer: Availability = Availability.Ready, files: Boolean = true,
  ) = readinessChecks(instance, account, engine, java, "gl4es", renderer, files)

  private fun List<Check>.byId(id: String) = first { it.id == id }

  @Test fun everythingInPlaceIsReady() {
    val c = checks()
    assertTrue(c.none { it.state == CheckState.Todo })
    assertEquals("Java 21", c.byId("java").title)
  }

  @Test fun noAccountIsAStepWithAnAction() {
    val c = checks(account = null).byId("account")
    assertEquals(CheckState.Todo, c.state)
    assertEquals("Sign in", c.action)
  }

  @Test fun noInstanceAsksForAVersionAndSkipsTheRest() {
    val c = checks(instance = null)
    assertEquals(listOf("account", "version"), c.map { it.id })
    assertEquals(CheckState.Todo, c.byId("version").state)
  }

  @Test fun missingRuntimeNamesTheVersionItNeeds() {
    val c = checks(java = listOf(17)).byId("java")
    assertEquals(CheckState.Todo, c.state)
    assertEquals("Java 21", c.title)
    assertEquals("Set up", c.action)
  }

  @Test fun rendererProblemsHaveNoDeadEndButton() {
    assertNull(checks(renderer = Availability.Unsupported("Needs Vulkan 1.1")).byId("renderer").action)
  }

  @Test fun anExplicitJavaChoiceWinsOverTheVersionGuess() {
    // An instance pinned to Java 8 is satisfied by Java 8 even though 1.21.4 would normally want 21.
    assertEquals(CheckState.Ok, checks(instance = inst(javaMajor = 8), java = listOf(8)).byId("java").state)
    // 16 is rounded up to the 17 build the app ships.
    assertEquals("Java 17", checks(instance = inst(javaMajor = 16), java = listOf(17)).byId("java").title)
  }

  @Test fun anUnreadableVersionIsNeverClaimedReady() {
    // Some runtime is installed, but whether it is the right one is only known once the version's JSON is read on Play.
    assertEquals(CheckState.Info, checks(instance = inst("24w14a"), java = listOf(21)).byId("java").state)
    assertEquals(CheckState.Todo, checks(instance = inst("24w14a"), java = emptyList()).byId("java").state)
  }

  @Test fun unavailableRendererExplainsWhy() {
    val c = checks(renderer = Availability.Missing("Install the MobileGlues app")).byId("renderer")
    assertEquals(CheckState.Todo, c.state)
    assertEquals("Install the MobileGlues app", c.detail)
  }

  @Test fun undownloadedFilesAreInformationNotAProblem() {
    assertEquals(CheckState.Info, checks(files = false).byId("files").state)
  }

  @Test fun aBuildWithoutTheEngineSaysSoPlainly() {
    val c = checks(engine = false).byId("engine")
    assertEquals(CheckState.Todo, c.state)
    assertNull(c.action) // the user cannot fix a build from inside the app
  }

  @Test fun javaGuessFollowsMojangsRequirements() {
    assertEquals(8, JavaRuntimes.guessMajor("1.12.2"))
    assertEquals(8, JavaRuntimes.guessMajor("1.16.5"))
    assertEquals(17, JavaRuntimes.guessMajor("1.17.1"))
    assertEquals(17, JavaRuntimes.guessMajor("1.20.4"))
    assertEquals(21, JavaRuntimes.guessMajor("1.20.5"))
    assertEquals(21, JavaRuntimes.guessMajor("1.21"))
    assertEquals(21, JavaRuntimes.guessMajor("1.20.5-rc1"))
    assertEquals(17, JavaRuntimes.guessMajor("1.20.4-pre2"))
    assertEquals(21, JavaRuntimes.guessMajor("1.21-pre1"))
    assertNull(JavaRuntimes.guessMajor("24w14a"))
    assertNull(JavaRuntimes.guessMajor("26.1"))
  }
}
