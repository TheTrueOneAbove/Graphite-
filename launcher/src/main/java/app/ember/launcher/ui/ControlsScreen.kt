@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.ember.launcher.ui

import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.ember.launcher.LauncherViewModel
import app.ember.launcher.core.controls.ButtonMode
import app.ember.launcher.core.controls.ControlButton
import app.ember.launcher.core.controls.ControlLayout
import app.ember.launcher.core.controls.GameKey
import app.ember.launcher.ui.theme.motion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun ControlsScreen(vm: LauncherViewModel, wide: Boolean, modifier: Modifier = Modifier) {
  val store = remember { vm.controlStore() }
  var layout by remember { mutableStateOf(store.load()) }
  var selectedId by remember { mutableStateOf<String?>(null) }
  val selected = layout.buttons.firstOrNull { it.id == selectedId }

  // One write per pause in editing, never per drag frame.
  LaunchedEffect(layout) { delay(400); withContext(Dispatchers.IO) { store.save(layout) } }

  val canvas: @Composable (Modifier) -> Unit = { m ->
    Canvas(layout, selectedId, onSelect = { selectedId = it }, onMove = { id, x, y -> layout = layout.with(layout.buttons.first { it.id == id }.copy(x = x, y = y)) }, modifier = m)
  }
  val panel: @Composable (Modifier) -> Unit = { m ->
    Column(m.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({
          val b = ControlButton(layout.nextId(), GameKey.ATTACK, 0.45f, 0.4f)
          layout = layout.copy(buttons = layout.buttons + b); selectedId = b.id
        }) { Icon(Icons.Rounded.Add, null); Spacer(Modifier.width(6.dp)); Text("Add") }
        OutlinedButton({ layout = ControlLayout.default(); selectedId = null }) { Icon(Icons.Rounded.RestartAlt, null); Spacer(Modifier.width(6.dp)); Text("Reset") }
      }
      if (selected == null) Text("Drag buttons to move them. Tap one to change its key, size and look.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      else ButtonEditor(selected, onChange = { layout = layout.with(it) }, onDelete = { layout = layout.without(selected.id); selectedId = null })
    }
  }

  Column(modifier.fillMaxSize().padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
    Text("Touch controls", Modifier.padding(start = 4.dp, top = 8.dp), style = MaterialTheme.typography.headlineMedium)
    if (wide) Row(Modifier.fillMaxSize().padding(bottom = 12.dp), Arrangement.spacedBy(16.dp)) {
      canvas(Modifier.weight(1f).align(Alignment.Top))
      panel(Modifier.width(280.dp).fillMaxSize())
    } else Column(Modifier.fillMaxSize().padding(bottom = 12.dp), Arrangement.spacedBy(12.dp)) {
      canvas(Modifier.fillMaxWidth())
      panel(Modifier.fillMaxWidth().weight(1f))
    }
  }
}

/** Landscape preview of the in-game screen; the buttons use fractional coordinates so what you see is what every device gets. */
@Composable
private fun Canvas(layout: ControlLayout, selectedId: String?, onSelect: (String?) -> Unit, onMove: (String, Float, Float) -> Unit, modifier: Modifier) {
  var size by remember { mutableStateOf(IntSize.Zero) }
  Box(
    modifier.aspectRatio(20f / 9f).clip(RoundedCornerShape(20.dp))
      .background(MaterialTheme.colorScheme.surfaceContainerHighest)
      .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
      .onSizeChanged { size = it }
      .pointerInput(Unit) { detectTapGestures { onSelect(null) } },
  ) {
    if (size.width > 0) layout.buttons.forEach { b ->
      key(b.id) { EditableButton(b, size, b.id == selectedId, onSelect = { onSelect(b.id) }, onMove = { x, y -> onMove(b.id, x, y) }) }
    }
  }
}

@Composable
private fun EditableButton(b: ControlButton, canvas: IntSize, selected: Boolean, onSelect: () -> Unit, onMove: (Float, Float) -> Unit) {
  val cur by rememberUpdatedState(b)
  val move by rememberUpdatedState(onMove)
  val select by rememberUpdatedState(onSelect)
  val scope = rememberCoroutineScope()
  val rubber = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
  var pressed by remember { mutableStateOf(false) }
  val scale by animateFloatAsState(if (pressed) 0.95f else 1f, motion(), label = "press")
  val density = LocalDensity.current
  val spring = motion<Offset>()

  val wPx = b.w * canvas.width
  val hPx = b.h * canvas.height
  val shape = RoundedCornerShape(14.dp)

  Box(
    Modifier
      .offset { IntOffset((b.x * canvas.width + rubber.value.x).roundToInt(), (b.y * canvas.height + rubber.value.y).roundToInt()) }
      .size(with(density) { wPx.toDp() }, with(density) { hPx.toDp() })
      .scale(scale)
      .alpha(b.opacity.coerceIn(0.2f, 1f) .let { if (selected) 1f else it + 0.2f })
      .clip(shape)
      .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer)
      .border(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, shape)
      .pointerInput(b.id) { detectTapGestures(onPress = { pressed = true; select(); tryAwaitRelease(); pressed = false }) }
      .pointerInput(b.id, canvas) {
        // Raw (unclamped) finger position so the button follows 1:1, then rubber-bands past the edges and springs back on release.
        var raw = Offset.Zero
        detectDragGestures(
          onDragStart = { raw = Offset(cur.x * canvas.width, cur.y * canvas.height) },
          onDragEnd = { scope.launch { rubber.animateTo(Offset.Zero, spring) } },
          onDragCancel = { scope.launch { rubber.animateTo(Offset.Zero, spring) } },
        ) { change, delta ->
          change.consume()
          raw += delta
          val maxX = canvas.width - cur.w * canvas.width
          val maxY = canvas.height - cur.h * canvas.height
          val clamped = Offset(raw.x.coerceIn(0f, maxX), raw.y.coerceIn(0f, maxY))
          val over = raw - clamped
          move(clamped.x / canvas.width, clamped.y / canvas.height)
          scope.launch { rubber.snapTo(Offset(over.x * 0.3f, over.y * 0.3f)) }
        }
      },
    contentAlignment = Alignment.Center,
  ) {
    Text(b.text, style = MaterialTheme.typography.labelLarge, color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer, maxLines = 1)
  }
}

@Composable
private fun ButtonEditor(b: ControlButton, onChange: (ControlButton) -> Unit, onDelete: () -> Unit) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      SectionTitle("Key", Modifier.weight(1f))
      IconButton(onDelete) { Icon(Icons.Rounded.Delete, "Delete button", tint = MaterialTheme.colorScheme.error) }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      GameKey.entries.forEach { k -> FilterChip(b.key == k, { onChange(b.copy(key = k)) }, { Text(k.label) }) }
    }
    SectionTitle("Behaviour")
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
      ButtonMode.entries.forEachIndexed { i, m ->
        SegmentedButton(b.mode == m, { onChange(b.copy(mode = m)) }, SegmentedButtonDefaults.itemShape(i, ButtonMode.entries.size)) {
          Text(when (m) { ButtonMode.HOLD -> "Hold"; ButtonMode.TOGGLE -> "Toggle"; ButtonMode.TAP -> "Tap" })
        }
      }
    }
    SectionTitle("Width")
    Slider(b.w, { onChange(b.copy(w = it, x = b.x.coerceAtMost(1f - it))) }, valueRange = 0.04f..0.3f)
    SectionTitle("Height")
    Slider(b.h, { onChange(b.copy(h = it, y = b.y.coerceAtMost(1f - it))) }, valueRange = 0.07f..0.4f)
    SectionTitle("Opacity")
    Slider(b.opacity, { onChange(b.copy(opacity = it)) }, valueRange = 0.2f..1f)
  }
}
