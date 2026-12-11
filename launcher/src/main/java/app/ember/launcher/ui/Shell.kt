@file:OptIn(ExperimentalMaterial3Api::class)

package app.ember.launcher.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ember.launcher.LauncherViewModel
import app.ember.launcher.core.Terms
import androidx.compose.ui.unit.IntOffset
import app.ember.launcher.ui.theme.EmberTheme
import app.ember.launcher.ui.theme.LocalReduceMotion
import app.ember.launcher.ui.theme.motion

private enum class Screen(val label: String, val icon: ImageVector) {
  HOME("Play", Icons.Rounded.Home),
  DOWNLOAD("Download", Icons.Rounded.CloudDownload),
  INSTANCES("Instances", Icons.Rounded.Inventory2),
  CONTROLS("Controls", Icons.Rounded.Gamepad),
  SETTINGS("Settings", Icons.Rounded.Settings),
}

@Composable
fun EmberApp(vm: LauncherViewModel) {
  val s = vm.settings
  val themeMode by s.themeMode.flow.collectAsStateWithLifecycle()
  val dynamic by s.dynamicColor.flow.collectAsStateWithLifecycle()
  val seed by s.seedColor.flow.collectAsStateWithLifecycle()
  val amoled by s.amoled.flow.collectAsStateWithLifecycle()

  val terms by s.termsAccepted.flow.collectAsStateWithLifecycle()
  val finish = rememberFinish()

  EmberTheme(themeMode, dynamic, seed, amoled) {
    val fade = motion<Float>() // inside the theme so reduced-motion is honoured
    // Nothing else is reachable until the EULA / usage terms have been accepted (the ViewModel enforces it too).
    Crossfade(Terms.accepted(terms), animationSpec = fade, label = "terms") { ok ->
      if (ok) Shell(vm) else LegalGate(onAccept = vm::acceptTerms, onDecline = finish)
    }
    CrashNotice()
  }
}

@Composable
private fun Shell(vm: LauncherViewModel) {
  var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
  val panels = remember { PanelHost() }
  val config = LocalConfiguration.current
  val wide = config.screenWidthDp >= 600
  // A phone on its side is wide but short: five labelled rail items would not fit, so the labels go.
  val shortScreen = config.screenHeightDp < 480
  // A renderer plugin may have been installed while we were in the background.
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshRenderers() }

  val cs = MaterialTheme.colorScheme
  val spec = motion<Float>()
  val slide = motion<IntOffset>()
  val reduce = LocalReduceMotion.current
  val density = LocalDensity.current
  val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
  // The dock gets out of the keyboard's way: typing is the task, navigation can wait.
  val ime = WindowInsets.ime
  val imeUp by remember { derivedStateOf { ime.getBottom(density) > 0 } }
  val dockInset = if (wide || imeUp) 0.dp else DockHeight + 12.dp * 2 + navBottom

  Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(cs.surface, cs.surfaceContainerLow)))) {
    Row(Modifier.fillMaxSize()) {
      if (wide) NavigationRail(Modifier.fillMaxHeight(), containerColor = Color.Transparent) {
        Spacer(Modifier.weight(1f))
        Screen.entries.forEach { sc ->
          NavigationRailItem(screen == sc, { screen = sc }, { Icon(sc.icon, sc.label) }, label = if (shortScreen) null else ({ Text(sc.label) }), alwaysShowLabel = !shortScreen)
        }
        Spacer(Modifier.weight(1f))
      }
      CompositionLocalProvider(LocalDockInset provides dockInset, LocalPanels provides panels) {
        AnimatedContent(
          screen,
          Modifier.weight(1f).fillMaxHeight()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(if (wide) WindowInsetsSides.Top + WindowInsetsSides.End + WindowInsetsSides.Bottom else WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .windowInsetsPadding(WindowInsets.ime),
          transitionSpec = {
            // New content arrives from the side it sits on in the nav (right for later tabs, left for earlier), and the old one
            // leaves the opposite way, so going back retraces the same path. Reduced motion gets a plain cross-fade.
            val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
            if (reduce) fadeIn(spec) togetherWith fadeOut(spec)
            else if (wide) (fadeIn(spec) + slideInVertically(slide) { dir * it / 14 }) togetherWith (fadeOut(spec) + slideOutVertically(slide) { -dir * it / 14 })
            else (fadeIn(spec) + slideInHorizontally(slide) { dir * it / 10 }) togetherWith (fadeOut(spec) + slideOutHorizontally(slide) { -dir * it / 10 })
          },
          label = "screen",
        ) { sc ->
          when (sc) {
            Screen.HOME -> HomeScreen(vm, wide, goDownload = { screen = Screen.DOWNLOAD }, goSettings = { screen = Screen.SETTINGS })
            Screen.DOWNLOAD -> DownloadScreen(vm, onCreated = { screen = Screen.INSTANCES })
            Screen.INSTANCES -> InstancesScreen(vm, goDownload = { screen = Screen.DOWNLOAD })
            Screen.CONTROLS -> ControlsScreen(vm, wide)
            Screen.SETTINGS -> SettingsScreen(vm)
          }
        }
      }
    }
    if (!wide) AnimatedVisibility(
      !imeUp, Modifier.align(Alignment.BottomCenter),
      enter = fadeIn(spec) + slideInVertically(slide) { it / 2 }, exit = fadeOut(spec) + slideOutVertically(slide) { it / 2 },
    ) {
      Dock(
        Screen.entries.map { DockItem(it.label, it.icon) }, screen.ordinal, { screen = Screen.entries[it] },
        Modifier.padding(start = 16.dp, end = 16.dp, bottom = navBottom + 12.dp).widthIn(max = 460.dp),
      )
    }
    CompositionLocalProvider(LocalPanels provides panels) { PanelLayer(panels) }
  }
}
