package org.olcbox.app.ui.sdui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer

/**
 * The site's hover feel for icons and buttons: on hover they lift and grow a little (springy), pressed they sink in.
 * Hover exists on desktop; on touch screens only the pressed state shows.
 */
internal fun Modifier.imbaHover(source: MutableInteractionSource, lift: Float = 3f, grow: Float = 1.08f): Modifier = composed {
    val hovered by source.collectIsHoveredAsState()
    val pressed by source.collectIsPressedAsState()
    val spec = spring<Float>(dampingRatio = 0.5f, stiffness = 650f)
    val dy by animateFloatAsState(if (pressed) 0f else if (hovered) -lift else 0f, spec, label = "hoverLift")
    val scale by animateFloatAsState(if (pressed) 0.92f else if (hovered) grow else 1f, spec, label = "hoverScale")
    this
        .hoverable(source)
        .graphicsLayer {
            translationY = dy * density
            scaleX = scale
            scaleY = scale
        }
}
