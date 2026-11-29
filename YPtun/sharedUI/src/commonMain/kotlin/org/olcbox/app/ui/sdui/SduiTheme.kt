package org.olcbox.app.ui.sdui

import org.olcbox.app.remote.AppConfig

private val defaultColors = mapOf(
    "ink" to "#111111", "paper" to "#FFFFFF", "cream" to "#F1EFE8",
    "yellow" to "#FFD731", "violet" to "#C9A4FF", "green" to "#55DB9C", "blue" to "#4A86F0",
)

/** "$ink" -> "#111111": the app config overrides the defaults of the site palette. */
internal fun themeColor(token: String): String? = AppConfig.data.theme.colors[token] ?: defaultColors[token]

/** Fills the fields the node does not set from its "class" in the app config (see [org.olcbox.app.remote.AppTheme]). */
internal fun SduiNode.withClass(): SduiNode {
    val c = cls?.let { AppConfig.data.theme.styles[it] } ?: return this
    return copy(
        cls = null,
        style = style ?: c.style, variant = variant ?: c.variant, bold = bold ?: c.bold, size = size ?: c.size,
        color = color ?: c.color, bg = bg ?: c.bg, radius = radius ?: c.radius,
        padding = padding ?: c.padding, paddingH = paddingH ?: c.paddingH, paddingV = paddingV ?: c.paddingV,
        paddingStart = paddingStart ?: c.paddingStart, paddingEnd = paddingEnd ?: c.paddingEnd,
        paddingTop = paddingTop ?: c.paddingTop, paddingBottom = paddingBottom ?: c.paddingBottom,
        width = width ?: c.width, height = height ?: c.height, maxWidth = maxWidth ?: c.maxWidth,
        fill = fill ?: c.fill, weight = weight ?: c.weight, spacing = spacing ?: c.spacing,
        align = align ?: c.align, arrange = arrange ?: c.arrange,
        shadow = shadow ?: c.shadow, shadowColor = shadowColor ?: c.shadowColor,
        border = border ?: c.border, caps = caps ?: c.caps,
        options = (c.options.orEmpty() + options.orEmpty()).ifEmpty { null },
    )
}
