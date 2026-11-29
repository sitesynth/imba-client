package org.olcbox.app.ui.sdui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import org.olcbox.app.ui.theme.imbaHardShadow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.olcbox.app.ui.i18n.AppLanguage
import org.olcbox.app.ui.i18n.LocalizationState
import org.olcbox.app.ui.splash.SplashDisk

/**
 * Bypass-blocks mode of the connect button.
 *  OFF  - the usual connection;
 *  AUTO - the usual connection first; if it does not come up (or drops), the WDTT channel takes over;
 *  ON   - only the WDTT channel (works where the usual protocols are blocked).
 */
object BypassMode {
    const val OFF = 0
    const val AUTO = 1
    const val ON = 2

    private val _mode = MutableStateFlow(
        SplashDisk.read("keep_bypass")?.decodeToString()?.trim()?.toIntOrNull()?.takeIf { it in OFF..ON } ?: OFF
    )
    val mode: StateFlow<Int> = _mode

    fun set(value: Int) {
        if (value !in OFF..ON) return
        _mode.value = value
        SplashDisk.write("keep_bypass", value.toString().encodeToByteArray())
    }
}

private val BypassRed = Color(0xFFE53935)

/**
 * Three-position 3D switch: a recessed cream track, a raised knob with a glossy top, ink outline and the site's hard
 * offset shadow. The knob slides (and can be dragged) between Off / Auto / On and turns red when bypass is on.
 * The title is an icon (an arrow jumping over a wall), not words.
 */
@Composable
internal fun BypassSwitch(mode: Int, onChange: (Int) -> Unit) {
    val ink = Color(0xFF111111)
    val trackShape = RoundedCornerShape(26.dp)
    val knobShape = RoundedCornerShape(22.dp)
    val trackW = 270.dp
    val pad = 5.dp
    val knobW = (trackW - pad * 2) / 3
    val knobH = 44.dp
    val pos by androidx.compose.animation.core.animateFloatAsState(
        targetValue = mode.toFloat(),
        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.62f, stiffness = 520f),
        label = "bypassKnob",
    )
    val on = mode != BypassMode.OFF
    val knobTop = if (on) Color(0xFFFF8A80) else Color(0xFFFFFFFF)
    val knobBottom = if (on) BypassRed else Color(0xFFCFCABD)
    val labels = listOf("OFF", "AUTO", "ON")
    val density = androidx.compose.ui.platform.LocalDensity.current

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        androidx.compose.material3.Icon(
            svgIcon("bypass")!!,
            contentDescription = null,
            tint = if (on) BypassRed else ink,
            modifier = Modifier.size(28.dp),
        )
        Box(
            Modifier
                .width(trackW)
                .height(knobH + pad * 2)
                .clip(trackShape)
                // recessed track: darker at the top edge, lighter at the bottom
                .background(Brush.verticalGradient(listOf(Color(0xFFD8D3C6), Color(0xFFF1EEE6))))
                .border(2.dp, ink, trackShape)
                .pointerInput(Unit) {
                    detectTapGestures { o ->
                        val w = size.width.toFloat()
                        onChange(((o.x / w) * 3f).toInt().coerceIn(0, 2))
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, _ ->
                        val w = size.width.toFloat()
                        val idx = ((change.position.x / w) * 3f).toInt().coerceIn(0, 2)
                        if (idx != mode) onChange(idx)
                        change.consume()
                    }
                },
        ) {
            // position captions engraved into the track
            Row(Modifier.fillMaxWidth().height(knobH + pad * 2), verticalAlignment = Alignment.CenterVertically) {
                labels.forEachIndexed { i, label ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Text(label, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = ink.copy(alpha = if (i == mode) 0f else 0.35f))
                    }
                }
            }
            // the raised knob
            Box(
                Modifier
                    .padding(start = pad, top = pad)
                    .offset(x = with(density) { (knobW.toPx() * pos).toDp() })
                    .width(knobW)
                    .height(knobH)
                    .imbaHardShadow(knobShape, 3.dp)
                    .clip(knobShape)
                    .background(Brush.verticalGradient(listOf(knobTop, knobBottom)))
                    .border(2.dp, ink, knobShape),
                contentAlignment = Alignment.Center,
            ) {
                // glossy highlight on the top edge
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 3.dp)
                        .fillMaxWidth(0.72f)
                        .height(7.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.55f))
                )
                Text(
                    labels[mode.coerceIn(0, 2)],
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (on) Color.White else ink,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}
