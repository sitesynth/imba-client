package org.olcbox.app.ui.sdui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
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

/** An icon drawn from SVG path data in the JSON; [spin] turns it (a record while the radio plays). */
@Composable
internal fun SduiPathIcon(pathData: String, viewport: Float, spin: Boolean, modifier: Modifier, tint: Color) {
    val icon = remember(pathData, viewport) {
        if (pathData.length > 8_000) null else runCatching {
            ImageVector.Builder("path", 24.dp, 24.dp, viewport, viewport)
                .addPath(PathParser().parsePathString(pathData).toNodes(), fill = SolidColor(Color.Black))
                .build()
        }.getOrNull()
    } ?: return
    val turn = rememberInfiniteTransition(label = "spin")
    val angle by turn.animateFloat(0f, 360f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "angle")
    Icon(icon, contentDescription = null, tint = tint, modifier = modifier.graphicsLayer { rotationZ = if (spin) angle else 0f })
}
