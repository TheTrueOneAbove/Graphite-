package app.ember.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.ember.launcher.ui.theme.motion

/**
 * Sign-in, "new instance" and the like are full-screen panels drawn inside the activity's own window, not dialogs or sheets.
 * A dialog or bottom sheet is a second OS window with its own insets, IME and lifecycle handling; a panel is just more
 * composition, so there is nothing extra to go wrong, and on a phone it has room for a text field and a keyboard.
 */
class PanelHost {
  var content: (@Composable (close: () -> Unit) -> Unit)? by mutableStateOf(null)
    private set

  fun open(content: @Composable (close: () -> Unit) -> Unit) { this.content = content }
  fun close() { content = null }
}

val LocalPanels = staticCompositionLocalOf { PanelHost() }

/** Draws the open panel above everything else, dock included. Back closes it. */
@Composable
fun PanelLayer(host: PanelHost, modifier: Modifier = Modifier) {
  val content = host.content
  val fade = motion<Float>()
  val slide = motion<IntOffset>()
  // The last panel stays composed while it animates out, so it doesn't empty before it disappears.
  val last = remember { arrayOfNulls<(@Composable (close: () -> Unit) -> Unit)>(1) }
  if (content != null) last[0] = content
  BackHandler(enabled = content != null) { host.close() }
  AnimatedVisibility(
    content != null, modifier,
    enter = fadeIn(fade) + slideInVertically(slide) { it / 12 },
    exit = fadeOut(fade) + slideOutVertically(slide) { it / 12 },
  ) {
    last[0]?.let { body ->
      Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { body(host::close) }
    }
  }
}

/** Title bar with a back arrow, then a scrolling column that makes room for the status bar, navigation bar and keyboard. */
@Composable
fun PanelScaffold(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
  // Composed after the layer's own handler, so it runs first: the system back gesture takes the same path as the arrow.
  BackHandler(onBack = onBack)
  Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 4.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
      IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
      Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1)
    }
    Column(
      Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 24.dp),
      Arrangement.spacedBy(12.dp),
    ) { content() }
  }
}
