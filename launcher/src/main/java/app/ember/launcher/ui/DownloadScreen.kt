@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.ember.launcher.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ember.launcher.Async
import app.ember.launcher.LauncherViewModel
import app.ember.launcher.core.loader.LoaderType
import app.ember.launcher.core.mojang.VersionManifest
import app.ember.launcher.core.mojang.VersionRef
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class Kind(val label: String, val types: Set<String>) {
  RELEASE("Release", setOf("release")), SNAPSHOT("Snapshot", setOf("snapshot")), OLD("Beta & Alpha", setOf("old_beta", "old_alpha"))
}

@Composable
fun DownloadScreen(vm: LauncherViewModel, onCreated: () -> Unit, modifier: Modifier = Modifier) {
  val manifest by vm.manifest.collectAsStateWithLifecycle()
  var kind by rememberSaveable { mutableStateOf(Kind.RELEASE) }
  var query by rememberSaveable { mutableStateOf("") }
  var picked by remember { mutableStateOf<VersionRef?>(null) }

  Column(modifier.fillMaxSize().padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
    Spacer(Modifier.height(8.dp))
    Text("New instance", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(horizontal = 4.dp))
    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Search versions") }, leadingIcon = { Icon(Icons.Rounded.Search, null) })
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Kind.entries.forEach { k -> FilterChip(kind == k, { kind = k }, { Text(k.label) }) }
    }
    when (val m = manifest) {
      Async.Loading -> Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) { CircularProgressIndicator() }
      is Async.Error -> Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
        Icon(Icons.Rounded.CloudOff, null, tint = MaterialTheme.colorScheme.outline)
        Text(m.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
        Button(vm::refreshManifest) { Icon(Icons.Rounded.Refresh, null); Spacer(Modifier.width(8.dp)); Text("Retry") }
      }
      is Async.Ready -> VersionList(m.value, kind, query) { picked = it }
    }
  }
  picked?.let { CreateInstanceDialog(vm, it, onDismiss = { picked = null }, onCreated = { picked = null; onCreated() }) }
}

@Composable
private fun VersionList(m: VersionManifest, kind: Kind, query: String, onPick: (VersionRef) -> Unit) {
  val list = remember(m, kind, query) { m.versions.filter { it.type in kind.types && it.id.contains(query.trim(), ignoreCase = true) } }
  LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    items(list, key = { it.id }) { v ->
      PressCard(Modifier.fillMaxWidth(), onClick = { onPick(v) }) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
          Column(Modifier.weight(1f)) {
            Text(v.id, style = MaterialTheme.typography.titleMedium)
            Text(v.releaseTime.take(10), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
          if (v.id == m.latest.release) Tag("Latest", emphasised = true) else if (v.id == m.latest.snapshot && kind == Kind.SNAPSHOT) Tag("Latest", emphasised = true)
        }
      }
    }
  }
}

@Composable
private fun CreateInstanceDialog(vm: LauncherViewModel, ref: VersionRef, onDismiss: () -> Unit, onCreated: () -> Unit) {
  var name by remember { mutableStateOf(ref.id) }
  var loader by remember { mutableStateOf(LoaderType.NONE) }
  var loaderVersion by remember(loader) { mutableStateOf<String?>(null) }
  var busy by remember { mutableStateOf(false) }
  var error by remember { mutableStateOf<String?>(null) }
  val scope = rememberCoroutineScope()
  val versions by produceState<List<String>?>(null, loader) {
    value = if (loader == LoaderType.NONE) emptyList() else vm.loaderVersions(loader, ref.id)
    loaderVersion = value?.firstOrNull()
  }

  AlertDialog(
    onDismissRequest = { if (!busy) onDismiss() },
    title = { Text("Minecraft ${ref.id}") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Name") })
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
          LoaderType.entries.forEachIndexed { i, l ->
            SegmentedButton(loader == l, { loader = l }, SegmentedButtonDefaults.itemShape(i, LoaderType.entries.size)) { Text(l.label) }
          }
        }
        if (loader != LoaderType.NONE) when {
          versions == null -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.width(18.dp).height(18.dp), strokeWidth = 2.dp); Text("Loading ${loader.label} versions…") }
          versions!!.isEmpty() -> Text("${loader.label} doesn't support ${ref.id} yet.", color = MaterialTheme.colorScheme.error)
          else -> Text("${loader.label} ${loaderVersion}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
      }
    },
    confirmButton = {
      Button(
        enabled = !busy && (loader == LoaderType.NONE || loaderVersion != null),
        onClick = {
          busy = true; error = null
          scope.launch {
            try { vm.createInstance(ref, name.trim(), loader, loaderVersion); onCreated() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "Could not create the instance"; busy = false }
          }
        },
      ) { Text(if (busy) "Creating…" else "Create") }
    },
    dismissButton = { TextButton(onDismiss, enabled = !busy) { Text("Cancel") } },
  )
}
