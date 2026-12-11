package app.ember.launcher.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.ember.launcher.ui.theme.motion
import kotlin.math.roundToInt

class DockItem(val label: String, val icon: ImageVector)

/** Height of the dock's pill; [LocalDockInset] adds the margins and the system bar on top of this. */
val DockHeight = 68.dp

/**
 * Floating tab bar. The screen scrolls underneath it (every scrolling screen pads by [LocalDockInset]), the way a raised
 * surface should: a near-opaque layer with a light top edge, never a translucent layer stacked on another translucent one.
 * The selection pill is one shape that slides between tabs on a critically damped spring, so a second tap mid-slide
 * simply retargets it. Each tab dips on pointer-down. No haptics: switching tabs is routine, not a moment.
 */
@Composable
fun Dock(items: List<DockItem>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
  val cs = MaterialTheme.colorScheme
  Surface(
    modifier, shape = RoundedCornerShape(32.dp), color = cs.surfaceContainerHigh.copy(alpha = 0.97f),
    shadowElevation = 10.dp, border = rimLight(),
  ) {
    BoxWithConstraints(Modifier.padding(6.dp)) {
      val itemWidth = maxWidth / items.size
      val position by animateFloatAsState(selected.toFloat(), motion(500f), label = "dock-pill")
      Box(
        Modifier.offset { IntOffset((itemWidth.toPx() * position).roundToInt(), 0) }
          .width(itemWidth).height(DockHeight - 12.dp).clip(RoundedCornerShape(26.dp)).background(cs.secondaryContainer),
      )
      Row(Modifier.fillMaxWidth()) {
        items.forEachIndexed { i, item -> DockTab(item, i == selected) { onSelect(i) } }
      }
    }
  }
}

@Composable
private fun RowScope.DockTab(item: DockItem, selected: Boolean, onClick: () -> Unit) {
  val cs = MaterialTheme.colorScheme
  val src = remember { MutableInteractionSource() }
  val tint by animateColorAsState(if (selected) cs.onSecondaryContainer else cs.onSurfaceVariant, motion(), label = "dock-tint")
  Column(
    Modifier.weight(1f).heightIn(min = DockHeight - 12.dp).pressScale(src, 0.9f).clip(RoundedCornerShape(26.dp))
      .selectable(selected, src, null, role = Role.Tab, onClick = onClick),
    Arrangement.Center, Alignment.CenterHorizontally,
  ) {
    Icon(item.icon, null, tint = tint)
    Text(
      item.label, color = tint, style = MaterialTheme.typography.labelSmall, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
      maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
  }
}
