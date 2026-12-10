@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.ember.launcher.ui

import android.os.Build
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import app.ember.launcher.core.Terms
import app.ember.launcher.core.runtime.Availability
import app.ember.launcher.core.runtime.EngineLocator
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

  Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(12.dp)) {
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
          Seeds.forEach { c ->
            Box(
              Modifier.size(44.dp).clip(CircleShape).background(Color(c)).clickable { s.seedColor.set(c) }
                .border(if (seed == c) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape),
              contentAlignment = Alignment.Center,
            ) { if (seed == c) Icon(Icons.Rounded.Check, "Selected", tint = Color.White) }
          }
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
      JavaRuntimes.KNOWN.forEach { m ->
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text("Java $m", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
          Tag(if (vm.runtimeInstalled(m)) "Installed" else "Not installed", emphasised = vm.runtimeInstalled(m))
        }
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

    Group("Where your data goes") {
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

    Group("About") {
      Text("Ember Launcher ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleSmall)
      Text("Native game engine: " + if (EngineLocator.find() == null) "not bundled in this build — the game can be prepared but not started." else "available", style = MaterialTheme.typography.bodySmall)
      Text("Open-source components", style = MaterialTheme.typography.labelLarge)
      Terms.NOTICES.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    Spacer(Modifier.height(24.dp))
  }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
  Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
    Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) { SectionTitle(title); content() }
  }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
  Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.bodyLarge)
      Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Switch(checked, onChange)
  }
}
