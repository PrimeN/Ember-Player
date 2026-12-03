package app.ember.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import app.ember.tv.player.PlayerInterfaces
import app.ember.tv.ui.*

@Composable
internal fun PlayerLayoutChoices(selected: String, onPick: (String) -> Unit) {
    val resources = LocalResources.current
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 8.dp
        val columns = if (maxWidth >= 440.dp) 4 else 2
        val width = ((maxWidth - gap * (columns - 1)) / columns).coerceAtMost(154.dp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap),
            maxItemsInEachRow = columns) {
            for ((id, label) in PlayerInterfaces.options) {
                val picked = id == selected
                Focusable({ onPick(id) }, Modifier.width(width).semantics { this.selected = picked },
                    radius = TvTokens.Shape.Control, container = if (picked) scheme.primaryContainer else scheme.surfaceVariant,
                    contentColor = if (picked) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                    focusedContainer = PillColor, focusedContent = OnPillColor, outline = false, focusedScale = TvTokens.Focus.None) {
                    Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        PlayerLayoutDiagram(id)
                        Row(Modifier.fillMaxWidth().padding(horizontal = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(resources.getString(label), Modifier.weight(1f), fontSize = TvTokens.Type.Compact.sp)
                            if (picked) Icon(Icons.Outlined.Check, null, Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerLayoutDiagram(layout: String) {
    val bright = Color.White.copy(alpha = .92f)
    val soft = Color.White.copy(alpha = .46f)
    Box(Modifier.fillMaxWidth().height(49.dp).clip(RoundedCornerShape(5.dp))
        .background(Brush.verticalGradient(listOf(Color(0xFF3A4150), Color(0xFF151820)))).padding(4.dp)) {
        when (layout) {
            PlayerInterfaces.STREAMING -> {
                DiagramButtons(Modifier.align(Alignment.TopStart), count = 3)
                Box(Modifier.align(Alignment.TopEnd).width(24.dp).height(3.dp).background(soft, CircleShape))
                DiagramProgress(Modifier.align(Alignment.BottomCenter), bright, soft)
            }
            PlayerInterfaces.BASIC -> Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                DiagramProgress(Modifier, bright, soft)
                DiagramButtons(count = 3)
            }
            else -> Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(if (layout == PlayerInterfaces.GLASS) Color.White.copy(alpha = .23f) else Color(0xF2121215), RoundedCornerShape(4.dp))
                .padding(horizontal = 5.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Box(Modifier.width(24.dp).height(3.dp).background(bright, CircleShape))
                DiagramProgress(Modifier, bright, soft)
                DiagramButtons(count = 5)
            }
        }
    }
}

@Composable
private fun DiagramProgress(modifier: Modifier, bright: Color, soft: Color) {
    Box(modifier.fillMaxWidth().height(2.dp).background(soft, CircleShape)) {
        Box(Modifier.fillMaxWidth(.48f).fillMaxHeight().background(bright, CircleShape))
    }
}

@Composable
private fun DiagramButtons(modifier: Modifier = Modifier, count: Int) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { index ->
            val primary = index == 1
            Box(Modifier.size(if (primary) 7.dp else 5.dp).background(Color.White.copy(alpha = if (primary) .95f else .5f), CircleShape))
        }
    }
}
