package app.ember.launcher.engine

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ember.launcher.LauncherApp
import app.ember.launcher.core.engine.LogRedactor
import app.ember.launcher.ui.theme.EmberTheme
import java.io.File

/** Opens in the launcher process after the game stops with an error: what happened, and the end of the game log. */
class GameExitActivity : ComponentActivity() {

  override fun onCreate(savedInstanceState: Bundle?) {
    enableEdgeToEdge()
    super.onCreate(savedInstanceState)
    val code = intent.getIntExtra(GameExit.EXTRA_CODE, -1)
    val signal = intent.getBooleanExtra(GameExit.EXTRA_SIGNAL, false)
    val note = intent.getStringExtra(GameExit.EXTRA_NOTE)
    val s = (application as LauncherApp).container.settings
    val log = tail(EngineFiles.logFile(this))
    setContent {
      EmberTheme(s.themeMode.flow.value, s.dynamicColor.flow.value, s.seedColor.flow.value, s.amoled.flow.value) {
        ExitScreen(
          code, signal, note, log,
          onCopy = { copy(log) }, onShare = { share(log) }, onBack = ::finish,
        )
      }
    }
  }

  /** The last lines only (a full log is megabytes), with credentials removed. */
  private fun tail(f: File, lines: Int = 300): List<String> = runCatching {
    f.takeIf { it.isFile }?.useLines { seq -> seq.toList().takeLast(lines) }.orEmpty().map(LogRedactor::redact)
  }.getOrDefault(emptyList())

  private fun copy(lines: List<String>) {
    (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Game log", lines.joinToString("\n")))
  }

  private fun share(lines: List<String>) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, lines.joinToString("\n"))
    startActivity(Intent.createChooser(send, "Share game log"))
  }
}

@Composable
private fun ExitScreen(code: Int, signal: Boolean, note: String?, log: List<String>, onCopy: () -> Unit, onShare: () -> Unit, onBack: () -> Unit) {
  Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
    Column(Modifier.safeDrawingPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Text("The game stopped", style = MaterialTheme.typography.headlineSmall)
      Text(
        buildString {
          append(if (signal) "It crashed in native code (signal $code). That is usually the graphics driver or running out of memory: try another renderer or give the game less RAM."
          else if (code == -1 && note != null) "It could not be started: $note"
          else "It exited with code $code. The end of the log below usually says why: a mod, the wrong Java version or a missing file.")
        },
        style = MaterialTheme.typography.bodyMedium,
      )
      val listState = rememberLazyListState()
      LaunchedEffect(log.size) { if (log.isNotEmpty()) listState.scrollToItem(log.lastIndex) }
      Surface(Modifier.weight(1f).fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = MaterialTheme.shapes.medium) {
        if (log.isEmpty()) Text("No log was written.", Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall)
        else LazyColumn(Modifier.padding(12.dp), state = listState) {
          items(log) { Text(it, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 14.sp) }
        }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onCopy) { Text("Copy") }
        OutlinedButton(onClick = onShare) { Text("Share") }
        Button(onClick = onBack, modifier = Modifier.weight(1f)) { Text("Back to launcher") }
      }
    }
  }
}
