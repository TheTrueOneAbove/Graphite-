@file:OptIn(ExperimentalMaterial3Api::class)

package app.ember.launcher.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.ScrollableState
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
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

/** Space the floating dock takes at the bottom of the screen: scrolling screens add it so their last item can clear it. */
val LocalDockInset = compositionLocalOf { 0.dp }

/** Feedback starts on pointer-down, not on release: the press spring is stiff so it lands within a couple of frames. */
@Composable
fun Modifier.pressScale(source: MutableInteractionSource, pressedScale: Float = 0.97f): Modifier {
  val pressed by source.collectIsPressedAsState()
  val scale by animateFloatAsState(if (pressed) pressedScale else 1f, motion(900f), label = "press")
  return graphicsLayer { scaleX = scale; scaleY = scale } // read in the layer: no recomposition per frame
}

/** Anything tappable that is not a card or button: it dips on pointer-down and springs back, with the system ripple on top. */
@Composable
fun Modifier.pressClickable(enabled: Boolean = true, role: Role? = Role.Button, pressedScale: Float = 0.98f, shape: Shape? = null, onClick: () -> Unit): Modifier {
  val src = remember { MutableInteractionSource() }
  // Order matters: scale outermost, then the clip the ripple needs. A background added after this call sits inside both.
  return pressScale(src, pressedScale).then(if (shape != null) Modifier.clip(shape) else Modifier).clickable(src, LocalIndication.current, enabled, null, role, onClick)
}

/**
 * Content dissolves at an edge only while there is more to scroll that way, instead of being cut by a hard line or divider.
 * [length] is the fade distance; the fade itself animates in and out as the list reaches either end.
 */
@Composable
fun Modifier.scrollEdgeFade(state: ScrollableState, length: Dp = 28.dp): Modifier {
  val canBack by remember(state) { derivedStateOf { state.canScrollBackward } }
  val canForward by remember(state) { derivedStateOf { state.canScrollForward } }
  val top by animateFloatAsState(if (canBack) 1f else 0f, motion(), label = "fade-top")
  val bottom by animateFloatAsState(if (canForward) 1f else 0f, motion(), label = "fade-bottom")
  return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val l = length.toPx().coerceAtMost(size.height / 2f)
    if (top > 0.01f) drawRect(
      Brush.verticalGradient(listOf(Color.Black.copy(alpha = 1f - top), Color.Black), startY = 0f, endY = l),
      size = Size(size.width, l), blendMode = BlendMode.DstIn,
    )
    if (bottom > 0.01f) drawRect(
      Brush.verticalGradient(listOf(Color.Black, Color.Black.copy(alpha = 1f - bottom)), startY = size.height - l, endY = size.height),
      topLeft = Offset(0f, size.height - l), size = Size(size.width, l), blendMode = BlendMode.DstIn,
    )
  }
}

/** The light edge a raised surface catches along its top: brighter at the top, gone by the bottom. */
@Composable
fun rimLight(): BorderStroke {
  val cs = MaterialTheme.colorScheme
  val dark = cs.surface.luminance() < 0.5f
  return BorderStroke(1.dp, Brush.verticalGradient(listOf(if (dark) Color.White.copy(alpha = 0.16f) else Color.White, cs.outlineVariant.copy(alpha = 0.35f))))
}

@Composable
fun PressCard(
  modifier: Modifier = Modifier, onClick: (() -> Unit)? = null,
  colors: androidx.compose.material3.CardColors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
  content: @Composable () -> Unit,
) {
  val src = remember { MutableInteractionSource() }
  val rim = rimLight()
  if (onClick == null) Card(modifier, shape = RoundedCornerShape(24.dp), colors = colors, border = rim) { content() }
  else Card(onClick, modifier.pressScale(src), shape = RoundedCornerShape(24.dp), colors = colors, border = rim, interactionSource = src) { content() }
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

/** What the big button does while nothing is being prepared. The label always names the next real step, not just "Play". */
class PrimaryAction(val label: String, val icon: ImageVector, val onClick: () -> Unit, val isLaunch: Boolean = false)

/** The one big button: idle it names the next step; while preparing it becomes its own progress bar and a cancel target. */
@Composable
fun LaunchButton(state: LaunchState, action: PrimaryAction, onCancel: () -> Unit, modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(20.dp)) {
  val busy = state is LaunchState.Preparing
  val progress by animateFloatAsState((state as? LaunchState.Preparing)?.progress ?: 0f, motion(300f), label = "progress")
  val cs = MaterialTheme.colorScheme
  val container by animateColorAsState(if (busy) cs.secondaryContainer else cs.primary, motion(), label = "container")
  val onColor by animateColorAsState(if (busy) cs.onSecondaryContainer else cs.onPrimary, motion(), label = "content")
  val fill = cs.primary
  val src = remember { MutableInteractionSource() }
  val haptic = LocalHapticFeedback.current
  Surface(
    onClick = { if (busy) onCancel() else { if (action.isLaunch) haptic.performHapticFeedback(HapticFeedbackType.LongPress); action.onClick() } },
    interactionSource = src, modifier = modifier.fillMaxWidth().heightIn(min = 64.dp).pressScale(src, 0.98f), shape = shape, color = container,
  ) {
    Box(Modifier.fillMaxWidth().drawBehind { if (busy) drawRect(fill.copy(alpha = 0.35f), size = Size(size.width * progress, size.height)) }, Alignment.CenterStart) {
      Row(Modifier.padding(horizontal = 24.dp, vertical = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        // The icon swaps with a cross-fade so the Play -> Cancel change reads as one control changing state.
        Crossfade(busy, animationSpec = motion(), label = "icon") { b -> Icon(if (b) Icons.Rounded.Close else action.icon, null, tint = onColor) }
        Text(
          if (state is LaunchState.Preparing) state.label else action.label, Modifier.weight(1f), color = onColor,
          style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}
