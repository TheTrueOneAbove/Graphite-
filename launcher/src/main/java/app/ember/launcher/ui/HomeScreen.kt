@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.ember.launcher.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ember.launcher.LaunchState
import app.ember.launcher.LauncherViewModel
import app.ember.launcher.SignInState
import app.ember.launcher.core.Terms
import app.ember.launcher.core.instance.Instance
import app.ember.launcher.core.loader.LoaderType
import app.ember.launcher.core.runtime.Renderers
import app.ember.launcher.ui.theme.Mono
import app.ember.launcher.ui.theme.motion

@Composable
fun HomeScreen(vm: LauncherViewModel, wide: Boolean, goDownload: () -> Unit, goSettings: () -> Unit, modifier: Modifier = Modifier) {
  val account by vm.activeAccount.collectAsStateWithLifecycle()
  val instance by vm.selectedInstance.collectAsStateWithLifecycle()
  val launch by vm.launchState.collectAsStateWithLifecycle()
  val renderers by vm.renderers.collectAsStateWithLifecycle()
  val installedJava by vm.runtimes.collectAsStateWithLifecycle()
  val downloaded by vm.downloaded.collectAsStateWithLifecycle()
  var showAccounts by rememberSaveable { mutableStateOf(false) }
  var showInstances by rememberSaveable { mutableStateOf(false) }

  val renderer = Renderers.byId(instance?.rendererId ?: "gl4es", renderers)
  val checks = remember(instance, account?.name, installedJava, renderers, downloaded) {
    readinessChecks(instance, account?.name, vm.engineAvailable, installedJava, renderer.name, vm.availability(renderer), instance?.versionId in downloaded)
  }
  val action = when {
    instance == null -> PrimaryAction("Choose a version", Icons.Rounded.CloudDownload, goDownload)
    account == null -> PrimaryAction("Sign in to play", Icons.Rounded.Person, { showAccounts = true })
    else -> PrimaryAction("Play", Icons.Rounded.PlayArrow, vm::launch, isLaunch = true)
  }
  val onCheck: (Check) -> Unit = { c ->
    when (c.id) { "account" -> showAccounts = true; "version" -> goDownload(); else -> goSettings() }
  }
  val problem = launch is LaunchState.Blocked || launch is LaunchState.Failed

  val header: @Composable () -> Unit = {
    TopBar(account?.name, account?.skinUrl) { showAccounts = true }
    Hero(instance, renderers.firstOrNull { it.id == instance?.rendererId }?.name, launch, action, vm::cancelLaunch) { if (instance == null) goDownload() else showInstances = true }
    LaunchResult(launch, goSettings, vm::dismissLaunch)
  }
  val details: @Composable () -> Unit = {
    ReadinessCard(checks, onCheck)
    LogCard(vm, forceOpen = problem)
    Text(Terms.DISCLAIMER, Modifier.padding(horizontal = 4.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
  }
  val inset = LocalDockInset.current

  if (wide) Row(modifier.fillMaxSize().padding(horizontal = 20.dp), Arrangement.spacedBy(16.dp)) {
    val a = rememberScrollState(); val b = rememberScrollState()
    Column(Modifier.weight(0.48f).fillMaxSize().scrollEdgeFade(a).verticalScroll(a).padding(top = 8.dp, bottom = inset + 20.dp), Arrangement.spacedBy(14.dp)) { header() }
    Column(Modifier.weight(0.52f).fillMaxSize().scrollEdgeFade(b).verticalScroll(b).padding(top = 8.dp, bottom = inset + 20.dp), Arrangement.spacedBy(14.dp)) { details() }
  } else {
    val s = rememberScrollState()
    Column(
      modifier.fillMaxSize().scrollEdgeFade(s).verticalScroll(s).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = inset + 20.dp),
      Arrangement.spacedBy(14.dp),
    ) { header(); details() }
  }

  if (showAccounts) AccountSheet(vm) { showAccounts = false }
  if (showInstances) InstancePicker(vm, onNew = { showInstances = false; goDownload() }) { showInstances = false }
}

@Composable
private fun TopBar(name: String?, skin: String?, onAccount: () -> Unit) {
  Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
    Text("Ember", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.headlineMedium)
    val src = remember { MutableInteractionSource() }
    Surface(
      onClick = onAccount, interactionSource = src, modifier = Modifier.pressScale(src), shape = RoundedCornerShape(50),
      color = MaterialTheme.colorScheme.surfaceContainerHigh, border = rimLight(),
    ) {
      Row(Modifier.padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        SkinFace(skin, name ?: "?", 32.dp)
        Text(name ?: "Sign in", Modifier.widthIn(max = 150.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
  }
}

/**
 * The instance you are about to play, large, with the one button under it. The header opens the instance picker; the button
 * sits in its own inset (outer radius 32, inset 12, so the button's 20 stays concentric with the card).
 */
@Composable
internal fun Hero(i: Instance?, rendererName: String?, launch: LaunchState, action: PrimaryAction, onCancel: () -> Unit, onPick: () -> Unit) {
  val cs = MaterialTheme.colorScheme
  val shape = RoundedCornerShape(32.dp)
  Column(
    Modifier.fillMaxWidth().clip(shape)
      .background(Brush.verticalGradient(listOf(cs.primaryContainer, cs.surfaceContainerHigh)))
      .drawBehind { // a soft ember glow from the top corner: depth without an image asset
        drawRect(Brush.radialGradient(listOf(cs.primary.copy(alpha = 0.28f), Color.Transparent), center = Offset(size.width * 0.92f, 0f), radius = size.width * 0.75f))
      }
      .border(rimLight(), shape),
  ) {
    Column(
      Modifier.fillMaxWidth().pressClickable(pressedScale = 0.985f, onClick = onPick).padding(start = 22.dp, end = 16.dp, top = 22.dp, bottom = 16.dp),
      Arrangement.spacedBy(8.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
          if (i == null) "Welcome" else "Minecraft ${i.mcVersion}", Modifier.weight(1f),
          style = MaterialTheme.typography.labelLarge, color = cs.onPrimaryContainer.copy(alpha = 0.72f),
        )
        Icon(if (i == null) Icons.Rounded.Add else Icons.Rounded.UnfoldMore, if (i == null) "Choose a version" else "Change instance", tint = cs.onPrimaryContainer.copy(alpha = 0.72f))
      }
      Text(
        i?.name ?: "Let's get you playing", style = MaterialTheme.typography.displaySmall, color = cs.onPrimaryContainer,
        maxLines = 2, overflow = TextOverflow.Ellipsis,
      )
      if (i == null) Text(
        "Download a version of Minecraft and Ember sets up everything around it.",
        style = MaterialTheme.typography.bodyMedium, color = cs.onPrimaryContainer.copy(alpha = 0.8f),
      ) else FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (i.loader != LoaderType.NONE) Tag(i.loader.label, emphasised = true)
        Tag(rendererName ?: i.rendererId)
        Tag(memoryLabel(i.memoryMb))
      }
    }
    Box(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) { LaunchButton(launch, action, onCancel) }
  }
}

internal fun memoryLabel(mb: Int): String { val gb = mb / 1024f; return if (gb % 1f == 0f) "${gb.toInt()} GB" else "%.1f GB".format(gb) }

@Composable
private fun LaunchResult(state: LaunchState, goSettings: () -> Unit, dismiss: () -> Unit) {
  val show = state is LaunchState.Blocked || state is LaunchState.Failed
  // Keep the last problem around while the card animates out, so it doesn't empty before it disappears.
  val last = remember { mutableStateOf<LaunchState?>(null) }
  if (show) last.value = state
  AnimatedVisibility(
    show,
    enter = expandVertically(motion<IntSize>()) + fadeIn(motion()),
    exit = shrinkVertically(motion<IntSize>()) + fadeOut(motion()),
  ) {
    val s = last.value
    val cs = MaterialTheme.colorScheme
    val (icon, title, text, container) = when (s) {
      is LaunchState.Blocked -> Quad(Icons.Rounded.WarningAmber, s.title, s.detail, cs.tertiaryContainer)
      is LaunchState.Failed -> Quad(Icons.Rounded.ErrorOutline, "Couldn't launch", s.message, cs.errorContainer)
      else -> return@AnimatedVisibility
    }
    PressCard(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = container)) {
      Column(Modifier.padding(start = 18.dp, end = 10.dp, top = 16.dp, bottom = 8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
          Icon(icon, null)
          Column(Modifier.weight(1f).padding(end = 8.dp), Arrangement.spacedBy(2.dp)) { Text(title, style = MaterialTheme.typography.titleSmall); Text(text, style = MaterialTheme.typography.bodySmall) }
        }
        Row(Modifier.align(Alignment.End)) {
          if (s is LaunchState.Blocked && s.opensSettings) TextButton(goSettings) { Text("Open settings") }
          TextButton(dismiss) { Text("Dismiss") }
        }
      }
    }
  }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

/** Launch output, folded away until it is useful: it opens by itself when a launch fails. */
@Composable
private fun LogCard(vm: LauncherViewModel, forceOpen: Boolean) {
  val lines by vm.log.collectAsStateWithLifecycle()
  val clipboard = LocalClipboardManager.current
  var open by rememberSaveable { mutableStateOf(false) }
  LaunchedEffect(forceOpen) { if (forceOpen) open = true }
  val turn by animateFloatAsState(if (open) 180f else 0f, motion(300f), label = "log-chevron")
  PressCard(Modifier.fillMaxWidth()) {
    Column {
      Row(Modifier.fillMaxWidth().pressClickable(onClick = { open = !open }).padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
          Text("Log", style = MaterialTheme.typography.titleMedium)
          Text(if (lines.isEmpty()) "Nothing yet" else "${lines.size} lines", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (open) IconButton({ clipboard.setText(AnnotatedString(lines.joinToString("\n"))) }, enabled = lines.isNotEmpty()) { Icon(Icons.Rounded.ContentCopy, "Copy log") }
        Icon(Icons.Rounded.ExpandMore, if (open) "Hide log" else "Show log", Modifier.padding(end = 12.dp).graphicsLayer { rotationZ = turn }, tint = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      AnimatedVisibility(
        open,
        enter = expandVertically(motion<IntSize>()) + fadeIn(motion()),
        exit = shrinkVertically(motion<IntSize>()) + fadeOut(motion()),
      ) {
        val state = rememberLazyListState()
        LaunchedEffect(lines.size) { if (lines.isNotEmpty()) state.animateScrollToItem(lines.lastIndex) }
        Box(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerLowest)) {
          if (lines.isEmpty()) Text("Launch output appears here.", Modifier.padding(14.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          else LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp).scrollEdgeFade(state, 16.dp), state, contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
            items(lines.size, key = { it }) { Text(lines[it], style = Mono, color = if (lines[it].startsWith("Error")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface) }
          }
        }
      }
    }
  }
}

@Composable
private fun AccountSheet(vm: LauncherViewModel, onDismiss: () -> Unit) {
  val accounts by vm.accounts.collectAsStateWithLifecycle()
  val active by vm.activeAccount.collectAsStateWithLifecycle()
  val state by vm.signIn.collectAsStateWithLifecycle()
  val clientId by vm.settings.clientId.flow.collectAsStateWithLifecycle()
  val ctx = LocalContext.current
  val clipboard = LocalClipboardManager.current
  val cs = MaterialTheme.colorScheme

  ModalBottomSheet(onDismissRequest = { vm.cancelSignIn(); onDismiss() }) {
    Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp), Arrangement.spacedBy(10.dp)) {
      Text("Accounts", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(bottom = 4.dp))
      accounts.forEach { a ->
        val selected = a.uuid == active?.uuid
        Row(
          Modifier.fillMaxWidth().pressClickable(role = androidx.compose.ui.semantics.Role.RadioButton, shape = RoundedCornerShape(20.dp)) { vm.settings.activeAccount.set(a.uuid) }
            .background(if (selected) cs.secondaryContainer else Color.Transparent).padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
          Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
        ) {
          SkinFace(a.skinUrl, a.name, 44.dp)
          Column(Modifier.weight(1f)) {
            Text(a.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (selected) "Playing as this account" else "Microsoft account", style = MaterialTheme.typography.bodySmall, color = if (selected) cs.onSecondaryContainer else cs.onSurfaceVariant)
          }
          IconButton({ vm.signOut(a.uuid) }) { Icon(Icons.Rounded.Delete, "Sign out ${a.name}") }
        }
      }
      if (accounts.isNotEmpty()) HorizontalDivider(Modifier.padding(vertical = 4.dp))
      when (val s = state) {
        SignInState.Idle, is SignInState.Failed -> {
          if (s is SignInState.Failed) Text(s.message, color = cs.error, style = MaterialTheme.typography.bodyMedium)
          OutlinedTextField(clientId, vm.settings.clientId.let { p -> { v: String -> p.set(v.trim()) } }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Azure client ID") }, supportingText = { Text("Needed unless one was built into this app. Must be approved for Minecraft API access.") })
          Button(vm::startSignIn, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Icon(Icons.Rounded.Person, null); Spacer(Modifier.width(8.dp)); Text("Sign in with Microsoft") }
        }
        is SignInState.Code -> Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
          Text("Enter this code at ${s.code.verificationUri.removePrefix("https://")}", style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
          Text(s.code.userCode, fontSize = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp, color = cs.primary)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ clipboard.setText(AnnotatedString(s.code.userCode)) }) { Text("Copy code") }
            Button({ ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(s.code.verificationUri))) }) { Text("Open page") }
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Text("Waiting for you to finish…", style = MaterialTheme.typography.bodySmall)
          }
          TextButton(vm::cancelSignIn) { Text("Cancel") }
        }
        SignInState.Working -> Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), Arrangement.Center, Alignment.CenterVertically) {
          CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Spacer(Modifier.width(12.dp)); Text("Checking Xbox and Minecraft ownership…")
        }
      }
    }
  }
}

@Composable
private fun InstancePicker(vm: LauncherViewModel, onNew: () -> Unit, onDismiss: () -> Unit) {
  val list by vm.instances.collectAsStateWithLifecycle()
  val selected by vm.selectedInstance.collectAsStateWithLifecycle()
  val cs = MaterialTheme.colorScheme
  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp), Arrangement.spacedBy(6.dp)) {
      Text("Instances", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(bottom = 6.dp))
      list.forEach { i ->
        val on = i.id == selected?.id
        Column(
          Modifier.fillMaxWidth().pressClickable(role = androidx.compose.ui.semantics.Role.RadioButton, shape = RoundedCornerShape(20.dp)) { vm.select(i.id); onDismiss() }
            .background(if (on) cs.secondaryContainer else Color.Transparent).padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
          Text(i.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
          Text(
            "${if (i.loader == LoaderType.NONE) "Minecraft" else i.loader.label} ${i.mcVersion}${if (on) " · Selected" else ""}", style = MaterialTheme.typography.bodySmall,
            color = if (on) cs.onSecondaryContainer else cs.onSurfaceVariant,
          )
        }
      }
      OutlinedButton(onNew, Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 52.dp)) { Icon(Icons.Rounded.Add, null); Spacer(Modifier.width(8.dp)); Text("New instance") }
    }
  }
}
