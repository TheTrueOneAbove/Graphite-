package app.ember.launcher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.ember.launcher.core.instance.Instance
import app.ember.launcher.core.runtime.Availability
import app.ember.launcher.core.runtime.JavaRuntimes
import app.ember.launcher.ui.theme.motion

enum class CheckState {
  /** Done. */ Ok,
  /** Blocks Play until the user does something. */ Todo,
  /** Not a problem: just what will happen next. */ Info,
}

/** [id] tells the caller which fix the button should run; [action] is that button's label. */
data class Check(val id: String, val state: CheckState, val title: String, val detail: String, val action: String? = null)

private const val JAVA_COPY = "One download of about 150 MB installs Java 8, 17 and 21."

/**
 * Everything Home says about whether Play will work, as plain data so it can be tested without a device.
 * Every line is something this build can actually know: nothing here is a guess dressed as a fact, except the Java version,
 * which comes from the version's id until the real requirement is read from its JSON at launch (then the launch result is the authority).
 */
fun readinessChecks(
  instance: Instance?,
  accountName: String?,
  engineAvailable: Boolean,
  installedJava: List<Int>,
  rendererName: String,
  renderer: Availability,
  filesDownloaded: Boolean,
): List<Check> = buildList {
  add(
    if (accountName != null) Check("account", CheckState.Ok, "Account", "Signed in as $accountName")
    else Check("account", CheckState.Todo, "Account", "Sign in with the Microsoft account that owns Minecraft: Java Edition.", "Sign in"),
  )
  if (instance == null) {
    add(Check("version", CheckState.Todo, "Minecraft version", "Pick a version to download and play.", "Choose"))
  } else {
    add(
      if (filesDownloaded) Check("files", CheckState.Ok, "Game files", "Downloaded")
      else Check("files", CheckState.Info, "Game files", "Downloaded from Mojang the first time you press Play."),
    )
    val needed = instance.javaMajor.takeIf { it > 0 }?.let(JavaRuntimes::pick) ?: JavaRuntimes.guessMajor(instance.mcVersion)
    add(
      when {
        needed != null && needed in installedJava -> Check("java", CheckState.Ok, "Java $needed", "Installed")
        needed != null -> Check("java", CheckState.Todo, "Java $needed", "Not installed yet. $JAVA_COPY", "Set up")
        // Snapshots and newer version names: the version's own JSON says what it needs, and that is only read on Play.
        installedJava.isEmpty() -> Check("java", CheckState.Todo, "Java", "Not installed yet. $JAVA_COPY", "Set up")
        else -> Check("java", CheckState.Info, "Java", "Installed: ${installedJava.joinToString(", ")}. Checked against this version when you press Play.")
      },
    )
    add(
      when (renderer) {
        Availability.Ready -> Check("renderer", CheckState.Ok, rendererName, "Graphics renderer is available")
        // No button: the renderer is chosen per instance (Instances > Settings), and Settings has nothing that fixes it.
        is Availability.Missing -> Check("renderer", CheckState.Todo, rendererName, renderer.reason)
        is Availability.Unsupported -> Check("renderer", CheckState.Todo, rendererName, renderer.reason)
      },
    )
  }
  if (!engineAvailable) add(Check("engine", CheckState.Todo, "Game engine", "This build was made without it, so the game cannot start. See launcher/README.md."))
}

/**
 * One calm line when everything is ready, the open list when something needs doing. Nothing scolds: a missing piece is a
 * step with a button, and a finished list folds itself away. Tapping the header opens or closes the details either way.
 */
@Composable
fun ReadinessCard(checks: List<Check>, onAction: (Check) -> Unit, modifier: Modifier = Modifier) {
  val todo = checks.count { it.state == CheckState.Todo }
  var open by rememberSaveable { mutableStateOf(todo > 0) }
  val turn by animateFloatAsState(if (open) 180f else 0f, motion(300f), label = "chevron")
  PressCard(modifier.fillMaxWidth()) {
    Column {
      Row(
        Modifier.fillMaxWidth().pressClickable(onClick = { open = !open }).padding(horizontal = 18.dp, vertical = 16.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
      ) {
        StatusIcon(if (todo == 0) CheckState.Ok else CheckState.Todo)
        Column(Modifier.weight(1f)) {
          Text(
            when (todo) { 0 -> "Ready to play"; 1 -> "One thing left"; else -> "$todo things left" },
            style = MaterialTheme.typography.titleMedium,
          )
          Text(
            checks.filter { if (todo == 0) it.state == CheckState.Ok else it.state == CheckState.Todo }.joinToString(" · ") { it.title },
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
          )
        }
        Icon(Icons.Rounded.ExpandMore, if (open) "Hide details" else "Show details", Modifier.graphicsLayer { rotationZ = turn }, tint = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      AnimatedVisibility(
        open,
        enter = expandVertically(motion<IntSize>()) + fadeIn(motion()),
        exit = shrinkVertically(motion<IntSize>()) + fadeOut(motion()),
      ) {
        Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 12.dp), Arrangement.spacedBy(2.dp)) {
          checks.forEach { CheckRow(it, onAction) }
        }
      }
    }
  }
}

@Composable
private fun CheckRow(c: Check, onAction: (Check) -> Unit) = Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
  StatusIcon(c.state)
  Column(Modifier.weight(1f)) {
    Text(c.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    Text(c.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
  if (c.action != null && c.state == CheckState.Todo) FilledTonalButton({ onAction(c) }, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) { Text(c.action) }
}

@Composable
private fun StatusIcon(state: CheckState) {
  val cs = MaterialTheme.colorScheme
  when (state) {
    CheckState.Ok -> Icon(Icons.Rounded.CheckCircle, null, tint = cs.primary)
    CheckState.Todo -> Icon(Icons.Rounded.RadioButtonUnchecked, null, tint = cs.tertiary)
    CheckState.Info -> Icon(Icons.Rounded.Schedule, null, tint = cs.outline)
  }
}
