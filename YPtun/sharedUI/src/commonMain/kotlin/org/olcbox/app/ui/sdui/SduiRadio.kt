package org.olcbox.app.ui.sdui

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
 * `radio` widget: the station's icon, the playing track running under it; a tap opens the player.
 * Options: url (the site), icon (image url), size (icon dp), idle_text (shown before anything plays).
 */
@Composable
internal fun SduiRadioWidget(options: Map<String, String>) {
    // nothing of the station is built in: without url and icon in the JSON (our own file) there is no widget
    val url = options["url"]?.takeIf { it.startsWith("https://") } ?: return
    val icon = options["icon"]?.takeIf { it.startsWith("https://") } ?: return
    val size = options["size"]?.toFloatOrNull() ?: 72f
    val now by RadioBridge.now.collectAsState()
    val line = now?.let { n -> listOf(n.artist, n.title).filter { it.isNotBlank() }.joinToString(" — ") }
        ?.takeIf { it.isNotBlank() } ?: options["idle_text"] ?: "Радио"
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width((size + 24).dp).clickable(
            indication = null, interactionSource = remember { MutableInteractionSource() },
        ) { RadioBridge.open?.invoke(url) },
    ) {
        SduiImage(SduiNode(type = "image", url = icon, width = size, height = size), Modifier, anyHttps = true)
        Text(
            text = line,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 12.sp,
            fontWeight = if (now?.playing == true) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
        )
    }
}
