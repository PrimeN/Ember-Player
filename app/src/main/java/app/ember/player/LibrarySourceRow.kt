package app.ember.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.ember.tv.ui.Focusable
import app.ember.tv.ui.OnPillColor
import app.ember.tv.ui.PillColor
import app.ember.tv.ui.TvTokens

@Composable
internal fun LibrarySourceRow(title: String, detail: String?, icon: ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Focusable(onClick, modifier.fillMaxWidth(), radius = TvTokens.Shape.Control, container = scheme.surfaceVariant.copy(alpha = .48f),
        contentColor = scheme.onSurface, focusedContainer = PillColor, focusedContent = OnPillColor, outline = false, focusedScale = 1f) {
        val ink = androidx.tv.material3.LocalContentColor.current
        Row(Modifier.fillMaxWidth().heightIn(min = 55.dp).padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(39.dp).background(ink.copy(alpha = .10f), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(22.dp), tint = ink)
            }
            Column(Modifier.weight(1f)) {
                Text(title, color = ink, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!detail.isNullOrEmpty()) Text(detail, color = ink.copy(alpha = .76f),
                    style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(18.dp), tint = ink)
        }
    }
}

@Composable
internal fun LibrarySourceEmpty(title: String, detail: String, icon: ImageVector, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier.widthIn(max = 330.dp).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(54.dp).background(scheme.primaryContainer, RoundedCornerShape(17.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(26.dp), tint = scheme.onPrimaryContainer)
        }
        Text(title, style = MaterialTheme.typography.titleMedium, color = scheme.onSurface, textAlign = TextAlign.Center)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}
