@file:OptIn(ExperimentalMaterial3Api::class)

package app.ember.launcher.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.ember.launcher.LauncherApp
import app.ember.launcher.LaunchState
import app.ember.launcher.ui.theme.motion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap

/** Feedback starts on pointer-down, not on release: the press spring is stiff so it lands within a couple of frames. */
@Composable
fun Modifier.pressScale(source: MutableInteractionSource, pressedScale: Float = 0.97f): Modifier {
  val pressed by source.collectIsPressedAsState()
  val scale by animateFloatAsState(if (pressed) pressedScale else 1f, motion(900f), label = "press")
  return graphicsLayer { scaleX = scale; scaleY = scale } // read in the layer: no recomposition per frame
}

@Composable
fun PressCard(
  modifier: Modifier = Modifier, onClick: (() -> Unit)? = null,
  colors: androidx.compose.material3.CardColors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
  content: @Composable () -> Unit,
) {
  val src = remember { MutableInteractionSource() }
  if (onClick == null) Card(modifier, shape = RoundedCornerShape(24.dp), colors = colors) { content() }
  else Card(onClick, modifier.pressScale(src), shape = RoundedCornerShape(24.dp), colors = colors, interactionSource = src) { content() }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) =
  Text(text, modifier.padding(start = 4.dp, top = 8.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)

@Composable
fun Tag(text: String, modifier: Modifier = Modifier, emphasised: Boolean = false) {
  Surface(modifier, shape = RoundedCornerShape(8.dp), color = if (emphasised) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest) {
    Text(text, Modifier.padding(horizontal = 8.dp, vertical = 3.dp), style = MaterialTheme.typography.labelMedium,
      color = if (emphasised) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, text: String, modifier: Modifier = Modifier) {
  Column(modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
    Icon(icon, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.outline)
    Spacer(Modifier.height(12.dp))
    Text(title, style = MaterialTheme.typography.titleMedium)
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

private val faceCache = ConcurrentHashMap<String, ImageBitmap>()

/** Player head from the skin texture: the 8x8 face plus its hat overlay, scaled with no smoothing to keep pixels crisp. */
@Composable
fun SkinFace(skinUrl: String?, name: String, size: Dp, modifier: Modifier = Modifier) {
  val http = (LocalContext.current.applicationContext as LauncherApp).container.http
  val face by produceState<ImageBitmap?>(skinUrl?.let(faceCache::get), skinUrl) {
    if (skinUrl == null || value != null) return@produceState
    value = withContext(Dispatchers.IO) {
      runCatching {
        http.newCall(Request.Builder().url(skinUrl).build()).execute().use { r ->
          val skin = BitmapFactory.decodeStream(r.body!!.byteStream())
          val s = skin.width / 64
          val out = Bitmap.createBitmap(8 * s, 8 * s, Bitmap.Config.ARGB_8888)
          val canvas = Canvas(out)
          canvas.drawBitmap(Bitmap.createBitmap(skin, 8 * s, 8 * s, 8 * s, 8 * s), 0f, 0f, null)
          canvas.drawBitmap(Bitmap.createBitmap(skin, 40 * s, 8 * s, 8 * s, 8 * s), 0f, 0f, null)
          Bitmap.createScaledBitmap(out, 64, 64, false).asImageBitmap()
        }
      }.getOrNull()?.also { faceCache[skinUrl] = it }
    }
  }
  Box(modifier.size(size).clip(RoundedCornerShape(size / 4)).background(MaterialTheme.colorScheme.primaryContainer), Alignment.Center) {
    face?.let { Image(it, null, Modifier.fillMaxSize(), filterQuality = FilterQuality.None) }
      ?: Text(name.take(1).uppercase(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
  }
}

/** The one big button: idle it says Play; while preparing it becomes its own progress bar and a cancel target. */
@Composable
fun LaunchButton(state: LaunchState, enabled: Boolean, onLaunch: () -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier) {
  val busy = state is LaunchState.Preparing
  val progress by animateFloatAsState((state as? LaunchState.Preparing)?.progress ?: 0f, motion(300f), label = "progress")
  val container by animateColorAsState(
    if (busy) MaterialTheme.colorScheme.secondaryContainer else if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
    motion(), label = "container",
  )
  val fill = MaterialTheme.colorScheme.primary
  val src = remember { MutableInteractionSource() }
  val haptic = LocalHapticFeedback.current
  Surface(
    onClick = { if (busy) onCancel() else { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onLaunch() } }, enabled = enabled || busy, interactionSource = src,
    modifier = modifier.fillMaxWidth().height(64.dp).pressScale(src, 0.98f),
    shape = RoundedCornerShape(24.dp), color = container,
  ) {
    Box(Modifier.fillMaxSize().drawBehind { if (busy) drawRect(fill.copy(alpha = 0.35f), size = Size(size.width * progress, size.height)) }, Alignment.CenterStart) {
      Row(Modifier.padding(horizontal = 24.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        val onColor = if (busy) MaterialTheme.colorScheme.onSecondaryContainer else if (enabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
        Icon(if (busy) Icons.Rounded.Close else Icons.Rounded.PlayArrow, null, tint = onColor)
        Text(
          if (state is LaunchState.Preparing) state.label else "Play", Modifier.weight(1f), color = onColor,
          style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}
