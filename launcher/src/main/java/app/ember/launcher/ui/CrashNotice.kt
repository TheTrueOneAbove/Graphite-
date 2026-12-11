package app.ember.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import app.ember.launcher.CrashReporter
import app.ember.launcher.ui.theme.Mono

/**
 * Shown on the first start after a crash. Drawn in the activity's own window rather than as a dialog: if windows were the
 * thing that crashed, a dialog here would crash again on every start. The text stays on the device until it is dismissed.
 */
@Composable
fun CrashNotice() {
  val ctx = LocalContext.current
  var report by remember { mutableStateOf(CrashReporter.pending(ctx)) }
  val clipboard = LocalClipboardManager.current
  val text = report ?: return
  Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(20.dp), Arrangement.spacedBy(12.dp)) {
      Text("Ember closed unexpectedly", style = MaterialTheme.typography.headlineSmall)
      Text(
        "This is what went wrong. Copy it and send it to whoever maintains this build. Nothing was sent anywhere.",
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerLowest)) {
        Box(Modifier.verticalScroll(rememberScrollState()).padding(14.dp)) { SelectionContainer { Text(text, style = Mono) } }
      }
      Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.End)) {
        OutlinedButton({ clipboard.setText(AnnotatedString(text)) }) { Text("Copy") }
        Button({ CrashReporter.clear(ctx); report = null }) { Text("Dismiss") }
      }
    }
  }
}
