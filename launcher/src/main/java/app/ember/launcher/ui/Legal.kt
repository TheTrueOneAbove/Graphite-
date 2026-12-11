package app.ember.launcher.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.ember.launcher.BuildConfig
import app.ember.launcher.core.Terms

/** The notice the Minecraft Usage Guidelines ask for. Always the exact [Terms.DISCLAIMER] wording. */
@Composable
fun DisclaimerNote(modifier: Modifier = Modifier) {
  Card(modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
    Text(
      Terms.DISCLAIMER, Modifier.padding(14.dp),
      style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onTertiaryContainer,
    )
  }
}

@Composable
fun LegalLinks(modifier: Modifier = Modifier) {
  val uri = LocalUriHandler.current
  Column(modifier) {
    listOf(
      "Minecraft End User License Agreement" to Terms.EULA_URL,
      "Minecraft Usage Guidelines" to Terms.USAGE_URL,
      "Microsoft Services Agreement" to Terms.SERVICES_URL,
      "Microsoft Privacy Statement" to Terms.PRIVACY_URL,
    ).forEach { (label, url) ->
      TextButton({ uri.openUri(url) }, Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f))
        Icon(Icons.Rounded.OpenInNew, null)
      }
    }
  }
}

/** Who is responsible for this build, as the Usage Guidelines require. Taken from `.env` at build time. */
@Composable
fun PublisherInfo(modifier: Modifier = Modifier) {
  val uri = LocalUriHandler.current
  val name = BuildConfig.LAUNCHER_PUBLISHER
  val contact = BuildConfig.LAUNCHER_CONTACT
  Column(modifier, Arrangement.spacedBy(4.dp)) {
    if (Terms.configured(name) && Terms.configured(contact)) {
      Text("Published by $name", style = MaterialTheme.typography.bodyMedium)
      val link = if ("://" in contact || "@" !in contact) contact else "mailto:$contact"
      TextButton({ runCatching { uri.openUri(link) } }) { Text("Contact: $contact") }
    } else {
      Text(
        "Publisher and contact are not set in this build. Set LAUNCHER_PUBLISHER and LAUNCHER_CONTACT in .env before distributing it.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
      )
    }
  }
}

/** Blocks the whole app until the user agrees. Declining closes it; nothing is downloaded or signed in beforehand. */
@Composable
fun LegalGate(onAccept: () -> Unit, onDecline: () -> Unit, modifier: Modifier = Modifier) {
  var agreed by rememberSaveable { mutableStateOf(false) }
  val cs = MaterialTheme.colorScheme
  Column(modifier.fillMaxSize().background(Brush.verticalGradient(listOf(cs.surface, cs.surfaceContainerLow))).windowInsetsPadding(WindowInsets.safeDrawing)) {
    val scroll = rememberScrollState()
    Column(Modifier.weight(1f).scrollEdgeFade(scroll).verticalScroll(scroll).padding(horizontal = 20.dp, vertical = 16.dp), Arrangement.spacedBy(16.dp)) {
      Text("Before you start", style = MaterialTheme.typography.headlineMedium)
      DisclaimerNote()
      Text(
        "Ember is an independent launcher. It needs your confirmation on these points before it signs you in or downloads anything.",
        style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
      )
      Terms.STATEMENTS.forEach { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Text("•"); Text(it, style = MaterialTheme.typography.bodyMedium) } }
      LegalLinks()
      PublisherInfo()
      val src = remember { MutableInteractionSource() }
      Row(
        Modifier.fillMaxWidth().pressScale(src, 0.985f).clip(RoundedCornerShape(20.dp))
          .toggleable(agreed, src, LocalIndication.current, role = Role.Checkbox, onValueChange = { agreed = it })
          .background(cs.surfaceContainer).padding(horizontal = 8.dp, vertical = 8.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
      ) {
        Checkbox(agreed, null)
        Text("I confirm the statements above and agree to the Minecraft EULA and Usage Guidelines.", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
      }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
      TextButton(onDecline) { Text("Decline and exit") }
      Column(Modifier.weight(1f)) {}
      Button(onAccept, enabled = agreed) { Text("Agree and continue") }
    }
  }
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findActivity()
  else -> null
}

@Composable
internal fun rememberFinish(): () -> Unit {
  val ctx = LocalContext.current
  return { ctx.findActivity()?.finish() }
}
