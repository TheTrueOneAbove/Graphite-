@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.ember.launcher.ui

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntSize
import app.ember.launcher.ui.theme.motion
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ember.launcher.BuildConfig
import app.ember.launcher.LauncherViewModel
import app.ember.launcher.RuntimeState
import app.ember.launcher.core.Terms
import app.ember.launcher.core.runtime.Availability
import app.ember.launcher.core.runtime.JavaRuntimes
import app.ember.launcher.ui.theme.Mono
import app.ember.launcher.ui.theme.Seeds

@Composable
fun SettingsScreen(vm: LauncherViewModel, modifier: Modifier = Modifier) {
  val s = vm.settings
  val themeMode by s.themeMode.flow.collectAsStateWithLifecycle()
  val dynamic by s.dynamicColor.flow.collectAsStateWithLifecycle()
  val seed by s.seedColor.flow.collectAsStateWithLifecycle()
  val amoled by s.amoled.flow.collectAsStateWithLifecycle()
  val clientId by s.clientId.flow.collectAsStateWithLifecycle()
  val threads by s.downloadThreads.flow.collectAsStateWithLifecycle()
  val renderers by vm.renderers.collectAsStateWithLifecycle()

  val scroll = rememberScrollState()
  Column(
    modifier.fillMaxSize().scrollEdgeFade(scroll).verticalScroll(scroll).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = LocalDockInset.current + 20.dp),
    Arrangement.spacedBy(14.dp),
  ) {
    Text("Settings", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.headlineMedium)

    Group("Appearance") {
      SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        listOf("System", "Light", "Dark").forEachIndexed { i, label ->
          SegmentedButton(themeMode == i, { s.themeMode.set(i) }, SegmentedButtonDefaults.itemShape(i, 3)) { Text(label) }
        }
      }
      if (Build.VERSION.SDK_INT >= 31) SwitchRow("Material You colours", "Follow your wallpaper", dynamic) { s.dynamicColor.set(it) }
      if (!dynamic || Build.VERSION.SDK_INT < 31) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Seeds.forEach { c -> SeedDot(c, seed == c) { s.seedColor.set(c) } }
        }
      }
      SwitchRow("Pure black", "Saves power on OLED screens in dark mode", amoled) { s.amoled.set(it) }
    }

    Group("Microsoft sign-in") {
      OutlinedTextField(
        clientId, { s.clientId.set(it.trim()) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Azure application (client) ID") },
        supportingText = { Text("Needed to sign in. Register an app at the Azure portal and have Mojang approve it for the Minecraft API.") },
      )
    }

    Group("Graphics") {
      Text("Vulkan: ${vm.caps.vulkanVersion.let { if (it == 0) "not available" else "${it shr 22}.${(it shr 12) and 0x3ff}" }}   ·   OpenGL ES: ${vm.caps.glesVersion shr 16}.${vm.caps.glesVersion and 0xffff}", style = MaterialTheme.typography.bodyMedium)
      renderers.forEach { r ->
        val a = vm.availability(r)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f)) {
            Text(r.name, style = MaterialTheme.typography.titleSmall)
            Text(when (a) { Availability.Ready -> r.summary; is Availability.Missing -> a.reason; is Availability.Unsupported -> a.reason }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
          Tag(if (a == Availability.Ready) "Ready" else "Unavailable", emphasised = a == Availability.Ready)
        }
      }
      Text("Renderer plugins (such as the MobileGlues app) are picked up automatically when installed.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    Group("Java runtimes") {
      val installed by vm.runtimes.collectAsStateWithLifecycle()
      val rt by vm.runtimeState.collectAsStateWithLifecycle()
      val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.importRuntimes(uri) }
      JavaRuntimes.KNOWN.forEach { m ->
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text("Java $m", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
          Tag(if (m in installed) "Installed" else "Not installed", emphasised = m in installed)
        }
      }
      Text(
        "Minecraft needs Java. Ember installs OpenJDK builds for Android (GPLv2 with Classpath Exception) taken from PojavLauncher's open-source release: " +
          "about 150 MB from github.com, once. A version the release does not contain stays \"Not installed\".",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      when (val r = rt) {
        is RuntimeState.Working -> {
          Text(r.label, style = MaterialTheme.typography.bodyMedium)
          if (r.progress != null) LinearProgressIndicator({ r.progress }, Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        is RuntimeState.Done -> {
          Text("Installed Java ${r.majors.joinToString(", ")}.", style = MaterialTheme.typography.bodyMedium)
          Text("File SHA-256 (compare with the release before trusting it):", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          SelectionContainer { Text(r.sha256, style = Mono) }
        }
        is RuntimeState.Failed -> Text(r.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        RuntimeState.Idle -> Unit
      }
      val busy = rt is RuntimeState.Working
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(vm::installRuntimes, Modifier.weight(1f), enabled = !busy) { Text(if (installed.isEmpty()) "Download and install" else "Reinstall") }
        OutlinedButton({ picker.launch(arrayOf("*/*")) }, enabled = !busy) { Text("Import file") }
      }
    }

    Group("Downloads") {
      Text("Parallel connections: $threads", style = MaterialTheme.typography.bodyMedium)
      Slider(threads.toFloat(), { s.downloadThreads.set(it.toInt()) }, valueRange = 1f..16f, steps = 14)
    }

    Group("Legal") {
      DisclaimerNote()
      Text(
        "Ember contains no Minecraft files. The game is downloaded from Mojang's servers to your device, for the account that owns it. " +
          "Minecraft is a trademark of Mojang Synergies AB; Ember uses the name only to say what it works with.",
        style = MaterialTheme.typography.bodySmall,
      )
      PublisherInfo()
      LegalLinks()
      Text(Terms.MODS_NOTE, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      OutlinedButton(vm::withdrawTerms, Modifier.fillMaxWidth()) { Text("Withdraw agreement") }
    }

    Group("Where your data goes", collapsible = true) {
      Text(
        "Your Microsoft tokens are encrypted on this device and sent only to Microsoft, Xbox and Minecraft services. There is no analytics and no Ember server.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(Terms.HOSTS_NOTE, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      Terms.HOSTS.forEach { h ->
        Column {
          Text(h.name, style = Mono)
          Text(h.why, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
    }

    Group("About", collapsible = true) {
      Text("Ember Launcher ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleSmall)
      Text("Game engine: " + if (vm.engineAvailable) "included" else "not included in this build, so the game can be prepared but not started.", style = MaterialTheme.typography.bodySmall)
      Text("Open-source components", style = MaterialTheme.typography.labelLarge)
      Terms.NOTICES.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
  }
}

/** A titled card. The title sits above it, not inside, so the card holds only the settings; long, rarely used groups fold away. */
@Composable
private fun Group(title: String, collapsible: Boolean = false, content: @Composable () -> Unit) {
  var open by rememberSaveable(title) { mutableStateOf(!collapsible) }
  val turn by animateFloatAsState(if (open) 180f else 0f, motion(300f), label = "group-chevron")
  Column {
    val header = if (collapsible) Modifier.pressClickable(shape = RoundedCornerShape(12.dp)) { open = !open } else Modifier
    Row(Modifier.fillMaxWidth().then(header).padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
      Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
      if (collapsible) Icon(Icons.Rounded.ExpandMore, if (open) "Collapse $title" else "Expand $title", Modifier.graphicsLayer { rotationZ = turn }, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    AnimatedVisibility(
      open,
      enter = expandVertically(motion<IntSize>()) + fadeIn(motion()),
      exit = shrinkVertically(motion<IntSize>()) + fadeOut(motion()),
    ) {
      PressCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) { content() } }
    }
  }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
  Row(Modifier.fillMaxWidth().pressClickable(role = Role.Switch, shape = RoundedCornerShape(12.dp)) { onChange(!checked) }.semantics { stateDescription = if (checked) "On" else "Off" }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.bodyLarge)
      Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Switch(checked, null)
  }
}

@Composable
private fun SeedDot(color: Int, selected: Boolean, onClick: () -> Unit) {
  val ring by animateDpAsState(if (selected) 3.dp else 0.dp, motion(), label = "seed-ring")
  Box(
    Modifier.size(44.dp).pressClickable(role = Role.RadioButton, pressedScale = 0.92f, shape = CircleShape, onClick = onClick)
      .background(Color(color), CircleShape).then(if (ring > 0.1.dp) Modifier.border(ring, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier),
    contentAlignment = Alignment.Center,
  ) { AnimatedVisibility(selected, enter = scaleIn(motion()) + fadeIn(motion()), exit = scaleOut(motion()) + fadeOut(motion())) { Icon(Icons.Rounded.Check, "Selected", tint = Color.White) } }
}
