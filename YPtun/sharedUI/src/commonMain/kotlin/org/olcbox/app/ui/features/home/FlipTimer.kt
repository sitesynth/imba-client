package org.olcbox.app.ui.features.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Colors of the flip clock; all of them can be set from the widget's JSON options. */
internal class FlipColors(val card: Color, val ink: Color, val shadow: Color)

private val CardW = 30.dp
private val CardH = 44.dp
private val Shadow = 3.dp

/** «HH:MM:SS» as neubrutalist flip cards: white card, thick ink border, hard offset shadow. */
@Composable
internal fun FlipTimer(time: String, colors: FlipColors, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        time.forEachIndexed { i, c ->
            if (c == ':') {
                Column(Modifier.width(8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(2) { Box(Modifier.size(6.dp).background(colors.ink)) }
                }
            } else {
                // one card per position, so only the digits that change flip
                androidx.compose.runtime.key(i) { FlipCard(c, colors) }
            }
        }
    }
}

@Composable
private fun FlipCard(digit: Char, colors: FlipColors) {
    var shown by remember { mutableStateOf(digit) }   // what the card shows when at rest
    var prev by remember { mutableStateOf(digit) }
    val flip = remember { Animatable(1f) }
    LaunchedEffect(digit) {
        if (digit == shown) return@LaunchedEffect
        prev = shown
        shown = digit
        flip.snapTo(0f)
        flip.animateTo(1f, tween(450, easing = FastOutLinearInEasing))
    }
    val p = flip.value
    val shape = RoundedCornerShape(6.dp)
    Box(Modifier.size(CardW + Shadow, CardH + Shadow)) {
        Box(Modifier.offset(Shadow, Shadow).size(CardW, CardH).background(colors.shadow, shape))
        Box(Modifier.size(CardW, CardH).clip(shape).background(colors.card).border(2.dp, colors.ink, shape)) {
            Column {
                // the new digit's top is already under the falling flap; the old bottom stays until covered
                Half(shown, top = true, colors)
                Half(if (p < 0.5f) prev else shown, top = false, colors)
            }
            if (p < 1f) {
                if (p < 0.5f) {
                    Half(prev, top = true, colors, Modifier.graphicsLayer {
                        transformOrigin = TransformOrigin(0.5f, 1f); rotationX = -180f * p; cameraDistance = 12f * density
                    })
                } else {
                    Half(shown, top = false, colors, Modifier.offset(y = CardH / 2).graphicsLayer {
                        transformOrigin = TransformOrigin(0.5f, 0f); rotationX = 180f * (1f - p); cameraDistance = 12f * density
                    })
                }
            }
            // the split line across the middle
            Box(Modifier.offset(y = CardH / 2 - 1.dp).fillMaxWidth().height(2.dp).background(colors.ink))
        }
    }
}

/** The top or bottom half of a card showing [digit]. */
@Composable
private fun Half(digit: Char, top: Boolean, colors: FlipColors, modifier: Modifier = Modifier) {
    val h: Dp = CardH / 2
    Box(modifier.size(CardW, h).clipToBounds().background(colors.card)) {
        Box(
            Modifier.width(CardW)
                .wrapContentHeight(if (top) Alignment.Top else Alignment.Bottom, unbounded = true)
                .height(CardH),
            contentAlignment = Alignment.Center,
        ) {
            Text(digit.toString(), color = colors.ink, fontSize = 28.sp, fontWeight = FontWeight.Black)
        }
    }
}
