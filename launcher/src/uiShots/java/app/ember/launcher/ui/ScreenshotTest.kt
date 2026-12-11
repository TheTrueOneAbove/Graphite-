package app.ember.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import app.ember.launcher.LaunchState
import app.ember.launcher.core.instance.Instance
import app.ember.launcher.core.loader.LoaderType
import app.ember.launcher.core.runtime.Availability
import app.ember.launcher.ui.theme.EmberTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders the stateless parts of the UI on the JVM (Robolectric native graphics) and writes PNGs to `build/screens/`,
 * so a layout can be looked at without a device. It also fails if a screen throws while composing.
 * The screens that need the ViewModel are not covered: it needs Android Keystore.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenshotTest {
  @get:Rule val rule = createComposeRule()

  private val inst = Instance(
    id = "1", name = "Survival 1.21", mcVersion = "1.21.4", versionId = "fabric-loader-0.16.9-1.21.4", loader = LoaderType.FABRIC,
    memoryMb = 4096, rendererId = "mobileglues",
  )
  private val todo = readinessChecks(inst, null, true, emptyList(), "MobileGlues", Availability.Ready, false)
  private val ready = readinessChecks(inst, "Steve", true, listOf(21), "MobileGlues", Availability.Ready, true)
  private val tabs = listOf("Play", "Download", "Instances", "Controls", "Settings").map { DockItem(it, Icons.Rounded.PlayArrow) }

  @Composable
  private fun Home(checks: List<Check>, launch: LaunchState, action: PrimaryAction, instance: Instance? = inst) = Box(Modifier.fillMaxSize()) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 40.dp), Arrangement.spacedBy(14.dp)) {
      Text("Ember", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.headlineMedium)
      Hero(instance, "MobileGlues", launch, action, {}, {})
      ReadinessCard(checks, {})
    }
    Dock(tabs, 0, {}, Modifier.align(Alignment.BottomCenter).padding(start = 16.dp, end = 16.dp, bottom = 24.dp))
  }

  private fun shot(name: String, dark: Boolean, content: @Composable () -> Unit) {
    rule.setContent {
      EmberTheme(if (dark) 2 else 1, false, 0xFFFF7043.toInt(), false) {
        val cs = MaterialTheme.colorScheme
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(cs.surface, cs.surfaceContainerLow)))) { content() }
      }
    }
    rule.waitForIdle()
    val out = File("build/screens").also { it.mkdirs() }
    File(out, "$name-${if (dark) "dark" else "light"}.png").outputStream().use {
      rule.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
    }
  }

  private val play = PrimaryAction("Play", Icons.Rounded.PlayArrow, {}, isLaunch = true)

  @Test fun homeTodoDark() = shot("home-todo", true) { Home(todo, LaunchState.Idle, play) }
  @Test fun homeTodoLight() = shot("home-todo", false) { Home(todo, LaunchState.Idle, play) }
  @Test fun homeReadyDark() = shot("home-ready", true) { Home(ready, LaunchState.Idle, play) }
  @Test fun homeReadyLight() = shot("home-ready", false) { Home(ready, LaunchState.Idle, play) }
  @Test fun homePreparingDark() = shot("home-preparing", true) { Home(ready, LaunchState.Preparing("Downloading game files  312/812", 0.38f), play) }
  @Test fun homeEmptyLight() = shot("home-empty", false) {
    Home(readinessChecks(null, null, true, emptyList(), "gl4es", Availability.Ready, false), LaunchState.Idle, PrimaryAction("Choose a version", Icons.Rounded.PlayArrow, {}), instance = null)
  }
}
