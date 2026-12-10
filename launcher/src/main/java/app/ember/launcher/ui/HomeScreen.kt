@file:OptIn(ExperimentalMaterial3Api::class)

package app.ember.launcher.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Person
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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ember.launcher.LaunchState
import app.ember.launcher.LauncherViewModel
import app.ember.launcher.SignInState
import app.ember.launcher.core.Terms
import app.ember.launcher.core.instance.Instance
import app.ember.launcher.core.runtime.Availability
import app.ember.launcher.core.runtime.Renderers
import app.ember.launcher.ui.theme.Mono

@Composable
fun HomeScreen(vm: LauncherViewModel, wide: Boolean, goDownload: () -> Unit, modifier: Modifier = Modifier) {
  val account by vm.activeAccount.collectAsStateWithLifecycle()
  val instance by vm.selectedInstance.collectAsStateWithLifecycle()
  val launch by vm.launchState.collectAsStateWithLifecycle()
  val renderers by vm.renderers.collectAsStateWithLifecycle()
  var showAccounts by remember { mutableStateOf(false) }
  var showInstances by remember { mutableStateOf(false) }

  val left: @Composable (Modifier) -> Unit = { m ->
    Column(m, Arrangement.spacedBy(12.dp)) {
      AccountCard(account?.name, account?.skinUrl, onClick = { showAccounts = true })
      InstanceCard(instance, renderers.firstOrNull { it.id == instance?.rendererId }?.name, onClick = { if (instance == null) goDownload() else showInstances = true })
      LaunchButton(launch, enabled = instance != null && account != null, onLaunch = vm::launch, onCancel = vm::cancelLaunch)
      if (account == null) Hint("Sign in with a Microsoft account that owns Minecraft: Java Edition to play.")
      LaunchResult(launch, vm::dismissLaunch)
      Text(Terms.DISCLAIMER, Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
    }
  }
  val right: @Composable (Modifier) -> Unit = { m ->
    Column(m, Arrangement.spacedBy(12.dp)) {
      SystemCheck(vm, instance)
      Console(vm, Modifier.weight(1f, fill = wide))
    }
  }

  if (wide) Row(modifier.fillMaxSize().padding(20.dp), Arrangement.spacedBy(16.dp)) {
    left(Modifier.weight(0.46f).verticalScroll(rememberScrollState()))
    right(Modifier.weight(0.54f).fillMaxSize())
  } else Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(12.dp)) {
    left(Modifier); right(Modifier.heightIn(min = 320.dp))
  }

  if (showAccounts) AccountSheet(vm) { showAccounts = false }
  if (showInstances) InstancePicker(vm, onNew = { showInstances = false; goDownload() }) { showInstances = false }
}

@Composable
private fun AccountCard(name: String?, skin: String?, onClick: () -> Unit) = PressCard(Modifier.fillMaxWidth(), onClick) {
  Row(Modifier.padding(16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    SkinFace(skin, name ?: "?", 52.dp)
    Column(Modifier.weight(1f)) {
      Text(name ?: "Not signed in", style = MaterialTheme.typography.titleMedium)
      Text(if (name == null) "Tap to sign in with Microsoft" else "Microsoft account", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Icon(Icons.Rounded.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InstanceCard(i: Instance?, rendererName: String?, onClick: () -> Unit) = PressCard(Modifier.fillMaxWidth(), onClick) {
  Column(Modifier.padding(16.dp), Arrangement.spacedBy(10.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) {
        Text(i?.name ?: "No instance yet", style = MaterialTheme.typography.titleLarge)
        Text(if (i == null) "Pick a version in the Download tab" else "Minecraft ${i.mcVersion}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      Icon(if (i == null) Icons.Rounded.Add else Icons.Rounded.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (i != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Tag(i.loader.label, emphasised = i.loader != app.ember.launcher.core.loader.LoaderType.NONE)
      Tag(rendererName ?: i.rendererId); Tag("${i.memoryMb / 1024f} GB".replace(".0 ", " "))
    }
  }
}

@Composable private fun Hint(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))

@Composable
private fun LaunchResult(state: LaunchState, dismiss: () -> Unit) {
  val (icon, title, text, container) = when (state) {
    is LaunchState.Blocked -> Quad(Icons.Rounded.WarningAmber, state.title, state.detail, MaterialTheme.colorScheme.tertiaryContainer)
    is LaunchState.Failed -> Quad(Icons.Rounded.ErrorOutline, "Couldn't launch", state.message, MaterialTheme.colorScheme.errorContainer)
    else -> return
  }
  PressCard(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = container)) {
    Row(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
      Icon(icon, null)
      Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.titleSmall); Text(text, style = MaterialTheme.typography.bodySmall) }
      TextButton(dismiss) { Text("Dismiss") }
    }
  }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

@Composable
private fun SystemCheck(vm: LauncherViewModel, i: Instance?) {
  val renderers by vm.renderers.collectAsStateWithLifecycle()
  val r = Renderers.byId(i?.rendererId ?: "gl4es", renderers)
  val avail = vm.availability(r)
  PressCard(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), Arrangement.spacedBy(10.dp)) {
      Text("System check", style = MaterialTheme.typography.titleMedium)
      CheckRow(avail == Availability.Ready, "Renderer: ${r.name}", when (avail) { Availability.Ready -> r.backend.label; is Availability.Missing -> avail.reason; is Availability.Unsupported -> avail.reason })
      CheckRow(false, "Native engine", "Not bundled in this build: the game cannot start yet")
    }
  }
}

@Composable
private fun CheckRow(ok: Boolean, title: String, detail: String) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
  Icon(if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber, null, Modifier.padding(top = 2.dp), tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary)
  Column { Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium); Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
}

@Composable
private fun Console(vm: LauncherViewModel, modifier: Modifier) {
  val lines by vm.log.collectAsStateWithLifecycle()
  val clipboard = LocalClipboardManager.current
  val state = rememberLazyListState()
  LaunchedEffect(lines.size) { if (lines.isNotEmpty()) state.animateScrollToItem(lines.lastIndex) }
  PressCard(modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Console", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        IconButton({ clipboard.setText(AnnotatedString(lines.joinToString("\n"))) }, enabled = lines.isNotEmpty()) { Icon(Icons.Rounded.ContentCopy, "Copy log") }
      }
      if (lines.isEmpty()) Text("Launch output appears here.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      else LazyColumn(Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 420.dp), state) {
        items(lines.size, key = { it }) { Text(lines[it], style = Mono, color = if (lines[it].startsWith("Error")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface) }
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

  ModalBottomSheet(onDismissRequest = { vm.cancelSignIn(); onDismiss() }) {
    Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp), Arrangement.spacedBy(12.dp)) {
      Text("Accounts", style = MaterialTheme.typography.headlineSmall)
      accounts.forEach { a ->
        Row(Modifier.fillMaxWidth().clickable { vm.settings.activeAccount.set(a.uuid) }.padding(vertical = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
          RadioButton(a.uuid == active?.uuid, { vm.settings.activeAccount.set(a.uuid) })
          SkinFace(a.skinUrl, a.name, 40.dp)
          Text(a.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
          IconButton({ vm.signOut(a.uuid) }) { Icon(Icons.Rounded.Delete, "Sign out") }
        }
      }
      HorizontalDivider()
      when (val s = state) {
        SignInState.Idle, is SignInState.Failed -> {
          if (s is SignInState.Failed) Text(s.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
          OutlinedTextField(clientId, vm.settings.clientId.let { p -> { v: String -> p.set(v.trim()) } }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Azure client ID") }, supportingText = { Text("Needed unless one was built into this app. Must be approved for Minecraft API access.") })
          Button(vm::startSignIn, Modifier.fillMaxWidth().height(52.dp)) { Icon(Icons.Rounded.Person, null); Spacer(Modifier.width(8.dp)); Text("Sign in with Microsoft") }
        }
        is SignInState.Code -> Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
          Text("Enter this code at ${s.code.verificationUri.removePrefix("https://")}", style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
          Text(s.code.userCode, fontSize = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp, color = MaterialTheme.colorScheme.primary)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ clipboard.setText(AnnotatedString(s.code.userCode)) }) { Text("Copy code") }
            Button({ ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(s.code.verificationUri))) }) { Text("Open page") }
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.height(18.dp).width(18.dp), strokeWidth = 2.dp); Text("Waiting for you to finish…", style = MaterialTheme.typography.bodySmall)
          }
          TextButton(vm::cancelSignIn) { Text("Cancel") }
        }
        SignInState.Working -> Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), Arrangement.Center, Alignment.CenterVertically) {
          CircularProgressIndicator(Modifier.height(20.dp).width(20.dp), strokeWidth = 2.dp); Spacer(Modifier.width(12.dp)); Text("Checking Xbox and Minecraft ownership…")
        }
      }
    }
  }
}

@Composable
private fun InstancePicker(vm: LauncherViewModel, onNew: () -> Unit, onDismiss: () -> Unit) {
  val list by vm.instances.collectAsStateWithLifecycle()
  val selected by vm.selectedInstance.collectAsStateWithLifecycle()
  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp), Arrangement.spacedBy(4.dp)) {
      Text("Instances", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(bottom = 8.dp))
      list.forEach { i ->
        Row(Modifier.fillMaxWidth().clickable { vm.select(i.id); onDismiss() }.padding(vertical = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
          RadioButton(i.id == selected?.id, { vm.select(i.id); onDismiss() })
          Column(Modifier.weight(1f)) { Text(i.name, style = MaterialTheme.typography.titleMedium); Text("${i.loader.label} ${i.mcVersion}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
      }
      OutlinedButton(onNew, Modifier.fillMaxWidth().padding(top = 8.dp)) { Icon(Icons.Rounded.Add, null); Spacer(Modifier.width(8.dp)); Text("New instance") }
    }
  }
}
