package org.olcbox.app.ui.sdui

import androidx.compose.foundation.basicMarquee
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow

/** What the radio plays, as the site reports it. */
data class RadioNow(val title: String, val artist: String, val playing: Boolean)

/**
 * A web radio over the app (which one — only the JSON says). The platform that can show it sets [open] and [control]
 * (macOS for now) and keeps [now] current; elsewhere [open] stays null and the widget is hidden.
 */
object RadioBridge {
    var open: ((url: String) -> Unit)? = null
    var control: ((cmd: String) -> Unit)? = null
    val now = MutableStateFlow<RadioNow?>(null)
}

/**
 * `radio` widget: a record that spins while the radio plays, the track running to its right; a tap opens
 * the player. Options: url (the site), icon_path (SVG path data of the record, black fill),
 * icon_viewport (its viewBox size, default 24), size (icon dp, default 26), color, idle_text.
 */
@Composable
internal fun SduiRadioWidget(options: Map<String, String>) {
    // nothing of the station is built in: without url and icon in the JSON (our own file) there is no widget
    val url = options["url"]?.takeIf { it.startsWith("https://") } ?: return
    val pathData = options["icon_path"]?.takeIf { it.length < 8_000 } ?: return
    val viewport = options["icon_viewport"]?.toFloatOrNull() ?: 24f
    val icon = remember(pathData, viewport) {
        runCatching {
            ImageVector.Builder("radio", 24.dp, 24.dp, viewport, viewport)
                .addPath(PathParser().parsePathString(pathData).toNodes(), fill = SolidColor(Color.Black))
                .build()
        }.getOrNull()
    } ?: return
    val size = options["size"]?.toFloatOrNull() ?: 26f
    val tint = sduiColor(options["color"]) ?: MaterialTheme.colorScheme.onSurface
    val now by RadioBridge.now.collectAsState()
    val line = now?.let { n -> listOf(n.artist, n.title).filter { it.isNotBlank() }.joinToString(" — ") }
        ?.takeIf { it.isNotBlank() } ?: options["idle_text"] ?: ""
    val spin = rememberInfiniteTransition(label = "record")
    val angle by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "angle")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(
            indication = null, interactionSource = remember { MutableInteractionSource() },
        ) { RadioBridge.open?.invoke(url) },
    ) {
        Icon(icon, contentDescription = null, tint = tint,
            modifier = Modifier.size(size.dp).graphicsLayer { rotationZ = if (now?.playing == true) angle else 0f })
        Spacer(Modifier.width(8.dp))
        Text(
            text = line,
            color = tint,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.weight(1f).basicMarquee(iterations = Int.MAX_VALUE),
        )
    }
}
