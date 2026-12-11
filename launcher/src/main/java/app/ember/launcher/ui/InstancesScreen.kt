@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.ember.launcher.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.unit.IntOffset
import app.ember.launcher.ModInstallState
import app.ember.launcher.ui.theme.LocalReduceMotion
import app.ember.launcher.ui.theme.motion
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Shortcut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ember.launcher.LauncherViewModel
import app.ember.launcher.MainActivity
import app.ember.launcher.R
import app.ember.launcher.core.files.Category
import app.ember.launcher.core.files.FileEntry
import app.ember.launcher.core.files.InstanceFiles
import app.ember.launcher.core.instance.GcPreset
import app.ember.launcher.core.instance.Instance
import app.ember.launcher.core.runtime.Availability
import app.ember.launcher.core.runtime.MobileGluesConfig
import app.ember.launcher.core.runtime.Renderers
import app.ember.launcher.ui.theme.Mono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
fun InstancesScreen(vm: LauncherViewModel, goDownload: () -> Unit, modifier: Modifier = Modifier) {
  val list by vm.instances.collectAsStateWithLifecycle()
  var openId by rememberSaveable { mutableStateOf<String?>(null) }
  val gridState = rememberLazyGridState()
  val open = list.firstOrNull { it.id == openId }
  if (open != null) BackHandler { openId = null }

  val fade = motion<Float>()
  val slide = motion<IntOffset>()
  val reduce = LocalReduceMotion.current
  // Opening slides the detail in from the right; closing sends it back the way it came (spatial consistency).
  AnimatedContent(
    open?.id, modifier.fillMaxSize(), label = "instances",
    transitionSpec = {
      val forward = targetState != null
      if (reduce) fadeIn(fade) togetherWith fadeOut(fade)
      else (fadeIn(fade) + slideInHorizontally(slide) { (if (forward) 1 else -1) * it / 8 }) togetherWith
        (fadeOut(fade) + slideOutHorizontally(slide) { (if (forward) -1 else 1) * it / 8 })
    },
  ) { id ->
    val inst = list.firstOrNull { it.id == id }
    if (inst != null) InstanceDetail(vm, inst, onBack = { openId = null }, Modifier)
    else InstanceGrid(vm, list, gridState, goDownload, onOpen = { openId = it })
  }
}

@Composable
private fun InstanceGrid(vm: LauncherViewModel, list: List<Instance>, gridState: LazyGridState, goDownload: () -> Unit, onOpen: (String) -> Unit) {
  val selected by vm.selectedInstance.collectAsStateWithLifecycle()
  val downloaded by vm.downloaded.collectAsStateWithLifecycle()
  var deleting by remember { mutableStateOf<Instance?>(null) }
  Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
    Row(Modifier.padding(top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
      Text("Instances", Modifier.weight(1f).padding(start = 4.dp), style = MaterialTheme.typography.headlineMedium)
      Button(goDownload) { Icon(Icons.Rounded.Add, null); Spacer(Modifier.width(6.dp)); Text("New") }
    }
    if (list.isEmpty()) EmptyState(Icons.Rounded.Inventory2, "No instances yet", "Download a Minecraft version to create one.")
    else LazyVerticalGrid(GridCells.Adaptive(300.dp), Modifier.fillMaxSize().scrollEdgeFade(gridState), gridState, contentPadding = PaddingValues(bottom = LocalDockInset.current + 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      items(list, key = { it.id }) { i ->
        PressCard(Modifier.fillMaxWidth(), onClick = { onOpen(i.id) }) {
          Column(Modifier.padding(16.dp), Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Column(Modifier.weight(1f)) {
                Text(i.name, style = MaterialTheme.typography.titleLarge, maxLines = 1)
                Text("Minecraft ${i.mcVersion}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
              if (i.id == selected?.id) Tag("Selected", emphasised = true)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Tag(i.loader.label); Tag(i.rendererId.substringBefore(':')); Tag(memoryLabel(i.memoryMb))
              if (i.versionId !in downloaded) Tag("Not downloaded")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              OutlinedButton({ vm.select(i.id) }, enabled = i.id != selected?.id) { Text("Select") }
              Spacer(Modifier.weight(1f))
              IconButton({ vm.duplicate(i) }) { Icon(Icons.Rounded.ContentCopy, "Duplicate") }
              IconButton({ deleting = i }) { Icon(Icons.Rounded.Delete, "Delete") }
            }
          }
        }
      }
    }
  }
  deleting?.let { d ->
    AlertDialog(
      onDismissRequest = { deleting = null }, title = { Text("Delete ${d.name}?") },
      text = { Text("This removes the instance and its worlds, mods and screenshots. Downloaded game files are kept.") },
      confirmButton = { TextButton({ vm.delete(d); deleting = null }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
      dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } },
    )
  }
}

private val Tabs = listOf("Settings") + Category.entries.map { it.label } + "Logs"

@Composable
private fun InstanceDetail(vm: LauncherViewModel, inst: Instance, onBack: () -> Unit, modifier: Modifier) {
  var tab by rememberSaveable { mutableIntStateOf(0) }
  Column(modifier.fillMaxSize()) {
    TopAppBar(
      title = { Text(inst.name, maxLines = 1) },
      navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
      colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
    )
    ScrollableTabRow(tab, containerColor = androidx.compose.ui.graphics.Color.Transparent, edgePadding = 12.dp) {
      Tabs.forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(t) }) }
    }
    when {
      tab == 0 -> InstanceSettings(vm, inst)
      tab == Tabs.lastIndex -> LogView(vm, inst)
      else -> FileList(vm, inst, Category.entries[tab - 1])
    }
  }
}

@Composable
private fun InstanceSettings(vm: LauncherViewModel, inst: Instance) {
  var d by remember(inst.id) { mutableStateOf(inst) }
  LaunchedEffect(d) { if (d != inst) { delay(350); vm.update(d) } } // debounce: one disk write per pause, not per keystroke
  val renderers by vm.renderers.collectAsStateWithLifecycle()
  val ctx = LocalContext.current
  val maxMb = remember { ((vm.deviceRamMb() * 3 / 4) / 256 * 256).toInt().coerceAtLeast(1024) }

  val scroll = rememberScrollState()
  Column(Modifier.fillMaxSize().scrollEdgeFade(scroll).verticalScroll(scroll).padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp + LocalDockInset.current), Arrangement.spacedBy(12.dp)) {
    OutlinedTextField(d.name, { d = d.copy(name = it) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Name") })

    SectionTitle("Memory")
    Text("${"%.2f".format(d.memoryMb / 1024f)} GB of ${"%.1f".format(maxMb / 1024f)} GB usable", style = MaterialTheme.typography.bodyMedium)
    Slider(d.memoryMb.toFloat().coerceIn(512f, maxMb.toFloat()), { d = d.copy(memoryMb = (it / 256).toInt() * 256) }, valueRange = 512f..maxMb.toFloat(), steps = (maxMb - 512) / 256 - 1)

    SectionTitle("Resolution")
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      Switch(d.width == 0, { d = if (it) d.copy(width = 0, height = 0) else d.copy(width = 1280, height = 720) })
      Text("Match screen")
    }
    if (d.width > 0) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      OutlinedTextField(d.width.toString(), { d = d.copy(width = it.filter(Char::isDigit).take(5).toIntOrNull() ?: 0) }, Modifier.weight(1f), singleLine = true, label = { Text("Width") })
      OutlinedTextField(d.height.toString(), { d = d.copy(height = it.filter(Char::isDigit).take(5).toIntOrNull() ?: 0) }, Modifier.weight(1f), singleLine = true, label = { Text("Height") })
    }

    SectionTitle("Java")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      FilterChip(d.javaMajor == 0, { d = d.copy(javaMajor = 0) }, { Text("Auto") })
      listOf(8, 17, 21, 25).forEach { m -> FilterChip(d.javaMajor == m, { d = d.copy(javaMajor = m) }, { Text("Java $m" + if (vm.runtimeInstalled(m)) "" else " (not installed)") }) }
    }

    SectionTitle("Graphics")
    renderers.forEach { r ->
      val avail = vm.availability(r)
      val ok = avail == Availability.Ready
      Row(Modifier.fillMaxWidth().selectable(d.rendererId == r.id, ok, onClick = { d = d.copy(rendererId = r.id) }).padding(vertical = 4.dp), Arrangement.spacedBy(8.dp), Alignment.Top) {
        RadioButton(d.rendererId == r.id, { d = d.copy(rendererId = r.id) }, enabled = ok)
        Column(Modifier.weight(1f)) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { Text(r.name, style = MaterialTheme.typography.titleSmall); Tag(r.backend.label) }
          Text(when (avail) { Availability.Ready -> r.summary; is Availability.Missing -> avail.reason; is Availability.Unsupported -> avail.reason }, style = MaterialTheme.typography.bodySmall,
            color = if (ok) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.tertiary)
          if (ok && !Renderers.supportsVersion(r, inst.mcVersion)) Text("Not recommended for ${inst.mcVersion}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
        }
      }
    }
    if (d.rendererId == Renderers.MOBILEGLUES_ID && renderers.firstOrNull { it.id == Renderers.MOBILEGLUES_ID }?.needsPlugin == false) {
      SectionTitle("MobileGlues options")
      MobileGluesConfig.options.forEach { o ->
        val current = MobileGluesConfig.values(d)[o.key] ?: 0
        Text(o.label, style = MaterialTheme.typography.bodyMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          o.choices.forEachIndexed { idx, c -> FilterChip(current == idx, { d = d.copy(rendererOptions = d.rendererOptions + (o.key to idx.toString())) }, { Text(c) }) }
        }
      }
    }

    SectionTitle("Performance")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { GcPreset.entries.forEach { g -> FilterChip(d.gc == g, { d = d.copy(gc = g) }, { Text(g.label) }) } }
    OutlinedTextField(d.jvmArgs, { d = d.copy(jvmArgs = it) }, Modifier.fillMaxWidth().animateContentSize(), label = { Text("Extra JVM arguments") }, placeholder = { Text("-Dfoo=bar") })
    OutlinedTextField(
      d.env.entries.joinToString("\n") { "${it.key}=${it.value}" },
      { text -> d = d.copy(env = text.lines().filter { '=' in it }.associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }.filterKeys { it.isNotEmpty() }) },
      Modifier.fillMaxWidth(), label = { Text("Environment variables (KEY=VALUE per line)") }, minLines = 2,
    )

    OutlinedButton({ pinShortcut(ctx, inst) }, Modifier.fillMaxWidth()) { Icon(Icons.Rounded.Shortcut, null); Spacer(Modifier.width(8.dp)); Text("Add home-screen shortcut") }
    Spacer(Modifier.height(24.dp))
  }
}

private fun pinShortcut(ctx: android.content.Context, i: Instance) {
  if (!ShortcutManagerCompat.isRequestPinShortcutSupported(ctx)) return
  val intent = Intent(ctx, MainActivity::class.java).setAction(MainActivity.ACTION_LAUNCH).putExtra(MainActivity.EXTRA_INSTANCE, i.id)
  val info = ShortcutInfoCompat.Builder(ctx, "instance-${i.id}").setShortLabel(i.name).setLongLabel("Play ${i.name}")
    .setIcon(IconCompat.createWithResource(ctx, R.mipmap.ic_launcher)).setIntent(intent).build()
  ShortcutManagerCompat.requestPinShortcut(ctx, info, null)
}

private fun formatSize(b: Long): String = when {
  b >= 1L shl 30 -> "%.1f GB".format(b / (1L shl 30).toFloat())
  b >= 1L shl 20 -> "%.1f MB".format(b / (1L shl 20).toFloat())
  b >= 1L shl 10 -> "%.0f KB".format(b / 1024f)
  else -> "$b B"
}

@Composable
private fun FileList(vm: LauncherViewModel, inst: Instance, cat: Category) {
  val gameDir = vm.dirsGameDir(inst)
  var tick by remember { mutableIntStateOf(0) }
  var deleting by remember { mutableStateOf<FileEntry?>(null) }
  val files by produceState<List<FileEntry>?>(null, inst.id, cat, tick) { value = withContext(Dispatchers.IO) { InstanceFiles.list(gameDir, cat) } }
  val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> vm.importFiles(inst, cat, uris) { tick++ } }
  // A finished Modrinth install lands in this folder, so refresh the list when it completes.
  val modState by vm.modInstall.collectAsStateWithLifecycle()
  LaunchedEffect(modState is ModInstallState.Done) { if (modState is ModInstallState.Done) tick++ }

  Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
      Text(InstanceFiles.dir(gameDir, cat).path.substringAfter("/Android/"), Modifier.weight(1f), style = Mono, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
      if (cat != Category.WORLDS && cat != Category.SCREENSHOTS) OutlinedButton({ picker.launch(arrayOf("*/*")) }) { Icon(Icons.Rounded.Add, null); Spacer(Modifier.width(6.dp)); Text("Import") }
    }
    val list = files
    val listState = rememberLazyListState()
    LazyColumn(Modifier.fillMaxSize().scrollEdgeFade(listState), listState, contentPadding = PaddingValues(bottom = LocalDockInset.current + 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      if (cat == Category.MODS) item(key = "mods-panel") { ModsPanel(vm, inst, tick) { tick++ } }
      if (list != null && list.isEmpty()) item(key = "empty") {
        Text("Nothing here yet. Files you add to this folder show up automatically.", Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      items(list.orEmpty(), key = { it.file.name }) { e ->
        PressCard(Modifier.fillMaxWidth()) {
          Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
              Text(e.name, style = MaterialTheme.typography.titleSmall, maxLines = 1)
              Text("${formatSize(e.size)} · ${DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(e.modified))}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (cat.canDisable) Switch(e.enabled, { on -> InstanceFiles.setEnabled(e, on); tick++ })
            IconButton({ deleting = e }) { Icon(Icons.Rounded.Delete, "Delete") }
          }
        }
      }
    }
  }
  deleting?.let { e ->
    AlertDialog(
      onDismissRequest = { deleting = null }, title = { Text("Delete ${e.name}?") }, text = { Text("This can't be undone.") },
      confirmButton = { TextButton({ InstanceFiles.delete(e); deleting = null; tick++ }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
      dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } },
    )
  }
}

@Composable
private fun LogView(vm: LauncherViewModel, inst: Instance) {
  val text by produceState("") {
    value = withContext(Dispatchers.IO) {
      java.io.File(vm.dirsGameDir(inst), "logs/latest.log").takeIf { it.isFile }?.readLines()?.takeLast(300)?.joinToString("\n") ?: ""
    }
  }
  if (text.isEmpty()) EmptyState(Icons.Rounded.Folder, "No log yet", "The game writes logs/latest.log after its first launch.")
  else {
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().scrollEdgeFade(scroll).verticalScroll(scroll).padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp + LocalDockInset.current)) { Text(text, style = Mono) }
  }
}
