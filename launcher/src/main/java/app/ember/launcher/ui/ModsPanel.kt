@file:OptIn(ExperimentalMaterial3Api::class)

package app.ember.launcher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ember.launcher.Async
import app.ember.launcher.LauncherViewModel
import app.ember.launcher.ModInstallState
import app.ember.launcher.core.instance.Instance
import app.ember.launcher.core.loader.LoaderType
import app.ember.launcher.core.mods.DistantHorizons
import app.ember.launcher.core.mods.DistantHorizons.Level
import app.ember.launcher.core.mods.ModHit
import app.ember.launcher.core.mods.ModPlan
import app.ember.launcher.core.runtime.Renderers
import app.ember.launcher.ui.theme.motion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** Everything above the jar list on the Mods tab: install status, the Distant Horizons check, and Modrinth search. */
@Composable
fun ModsPanel(vm: LauncherViewModel, inst: Instance, tick: Int, onChanged: () -> Unit) {
  Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.spacedBy(12.dp)) {
    InstallBanner(vm)
    DistantHorizonsCard(vm, inst, tick, onChanged)
    ModSearch(vm, inst, tick, onChanged)
  }
}

@Composable
private fun InstallBanner(vm: LauncherViewModel) {
  val state by vm.modInstall.collectAsStateWithLifecycle()
  // A finished install clears itself; errors stay until dismissed so they can't be missed.
  LaunchedEffect(state) { if (state is ModInstallState.Done) { delay(3500); vm.dismissModInstall() } }
  AnimatedVisibility(state !is ModInstallState.Idle, enter = expandVertically(motion()) + fadeIn(motion()), exit = shrinkVertically(motion()) + fadeOut(motion())) {
    val failed = state is ModInstallState.Failed
    PressCard(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = if (failed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer)) {
      Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
        when (val s = state) {
          is ModInstallState.Working -> {
            Text(s.label, style = MaterialTheme.typography.titleSmall, maxLines = 1)
            val p by animateFloatAsState(s.progress ?: 0f, motion(300f), label = "mod")
            if (s.progress == null) LinearProgressIndicator(Modifier.fillMaxWidth()) else LinearProgressIndicator({ p }, Modifier.fillMaxWidth())
          }
          is ModInstallState.Done -> Text(s.message, style = MaterialTheme.typography.titleSmall)
          is ModInstallState.Failed -> {
            Text("Install failed", style = MaterialTheme.typography.titleSmall)
            Text(s.message, style = MaterialTheme.typography.bodySmall)
            Row { Spacer(Modifier.weight(1f)); TextButton(vm::dismissModInstall) { Text("Dismiss") } }
          }
          ModInstallState.Idle -> Unit
        }
      }
    }
  }
}

@Composable
private fun DistantHorizonsCard(vm: LauncherViewModel, inst: Instance, tick: Int, onChanged: () -> Unit) {
  val renderers by vm.renderers.collectAsStateWithLifecycle()
  val install by vm.modInstall.collectAsStateWithLifecycle()
  val renderer = Renderers.byId(inst.rendererId, renderers)
  val notes = remember(inst, renderer) { DistantHorizons.check(inst, renderer, vm.deviceRamMb()) }
  val plan by produceState<Async<ModPlan?>>(Async.Loading, inst.mcVersion, inst.loader) {
    value = if (inst.loader == LoaderType.NONE) Async.Ready(null) else try {
      Async.Ready(vm.modPlan(DistantHorizons.PROJECT, inst))
    } catch (e: CancellationException) { throw e
    } catch (e: Exception) { Async.Error(e.message ?: "Could not reach Modrinth") }
  }
  val installed = remember(tick, install) { vm.modsInstalled(inst) }
  val working = install is ModInstallState.Working

  PressCard(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), Arrangement.spacedBy(10.dp)) {
      Column {
        Text("Distant Horizons", style = MaterialTheme.typography.titleLarge)
        Text("See far beyond your render distance.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      notes.forEach { NoteRow(it) }

      val p = plan
      val build = (p as? Async.Ready)?.value?.main
      val have = build?.let { installed[it.projectId] }
      when {
        inst.loader == LoaderType.NONE -> Unit
        p is Async.Loading -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
          CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp); Text("Checking Modrinth…", style = MaterialTheme.typography.bodySmall)
        }
        p is Async.Error -> Text(p.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        build == null -> Text("No Distant Horizons build for Minecraft ${inst.mcVersion} on ${inst.loader.label}.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        else -> Text(
          "Latest: ${build.version.versionNumber} · ${"%.0f".format(build.file.size / 1_048_576f)} MB" + if (have == build.file.filename) " · installed" else if (have != null) " · update available" else "",
          style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      val fix = remember(inst, renderers) { DistantHorizons.recommend(inst, renderers.map { it to vm.availability(it) }, vm.deviceRamMb()) }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (fix != inst) OutlinedButton({ vm.update(fix) }) { Text("Apply recommended") }
        Button(
          { vm.installMod(inst, DistantHorizons.PROJECT, onChanged) },
          enabled = !working && build != null && have != build.file.filename,
        ) { Text(if (have != null && have != build?.file?.filename) "Update" else if (have != null) "Installed" else "Install") }
      }
    }
  }
}

@Composable
private fun NoteRow(n: DistantHorizons.Note) {
  val cs = MaterialTheme.colorScheme
  val (icon, tint) = when (n.level) {
    Level.OK -> Icons.Rounded.CheckCircle to cs.primary
    Level.INFO -> Icons.Rounded.Info to cs.outline
    Level.WARN -> Icons.Rounded.Warning to cs.tertiary
    Level.BLOCK -> Icons.Rounded.Error to cs.error
  }
  Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
    Icon(icon, null, Modifier.size(18.dp).padding(top = 1.dp), tint = tint)
    Text(n.text, style = MaterialTheme.typography.bodySmall, color = if (n.level == Level.BLOCK) cs.error else cs.onSurface)
  }
}

@Composable
private fun ModSearch(vm: LauncherViewModel, inst: Instance, tick: Int, onChanged: () -> Unit) {
  var query by rememberSaveable { mutableStateOf("") }
  val install by vm.modInstall.collectAsStateWithLifecycle()
  val installed = remember(tick, install) { vm.modsInstalled(inst) }
  val results by produceState<Async<List<ModHit>>>(Async.Ready(emptyList()), query, inst.mcVersion, inst.loader) {
    if (query.trim().length < 2 || inst.loader == LoaderType.NONE) { value = Async.Ready(emptyList()); return@produceState }
    delay(400) // typing cancels this produceState, so a request goes out only after a pause
    value = Async.Loading
    value = try { Async.Ready(vm.searchMods(query, inst)) } catch (e: CancellationException) { throw e
    } catch (e: Exception) { Async.Error(e.message ?: "Search failed") }
  }

  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    OutlinedTextField(
      query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
      label = { Text(if (inst.loader == LoaderType.NONE) "Mods need Fabric or Quilt" else "Search Modrinth for ${inst.mcVersion} ${inst.loader.label} mods") },
      leadingIcon = { Icon(Icons.Rounded.Search, null) }, enabled = inst.loader != LoaderType.NONE,
    )
    when (val r = results) {
      Async.Loading -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
      is Async.Error -> Text(r.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
      is Async.Ready -> {
        if (r.value.isEmpty() && query.trim().length >= 2) Text("No mods found for this version and loader.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        r.value.forEach { hit ->
          val have = hit.projectId in installed
          PressCard(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
              Column(Modifier.weight(1f)) {
                Text(hit.title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                Text("${hit.author} · ${compact(hit.downloads)} downloads", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(hit.description, style = MaterialTheme.typography.bodySmall, maxLines = 2, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
              if (have) Tag("Installed", emphasised = true)
              else OutlinedButton({ vm.installMod(inst, hit.projectId, onChanged) }, enabled = install !is ModInstallState.Working) { Text("Install") }
            }
          }
        }
      }
    }
  }
}

private fun compact(n: Long) = when {
  n >= 1_000_000 -> "%.1fM".format(n / 1_000_000f)
  n >= 1_000 -> "%.0fK".format(n / 1_000f)
  else -> n.toString()
}
