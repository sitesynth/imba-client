package org.olcbox.app.ui.sdui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Our own crisp line icons (SVG path data, 24x24 viewBox, 1.8 stroke, round caps) in one style with the city symbols.
 * Black by default; the Icon's tint recolors them (grey when inactive, white on dark).
 */
private val svgPaths = mapOf(
    // shield with a check
    "vpn" to "M12 3l7 3v5.5c0 4.6-3 7.7-7 9.5-4-1.8-7-4.9-7-9.5V6l7-3zM9 12l2.2 2.2L15 10.4",
    // SIM card with the chip
    "sim" to "M8 3h6.5L19 7.5V20a1 1 0 01-1 1H8a1 1 0 01-1-1V4a1 1 0 011-1zM10 12h5v5h-5zM10 14.5h5M12.5 12v5",
    // bank card
    "card" to "M4 6h16a1 1 0 011 1v10a1 1 0 01-1 1H4a1 1 0 01-1-1V7a1 1 0 011-1zM3 10h18M6.5 15h4",
    // support: headset
    "support" to "M5 14v-2a7 7 0 0114 0v2M5 14h2.5v4H6a1 1 0 01-1-1v-3zM19 14h-2.5v4H18a1 1 0 001-1v-3zM17 18c0 1.5-2 2.5-5 2.5",
    // bypass blocks: an arrow jumping over a wall
    // bypass blocks («БС»): a padlock inside a circular arrow
    "bypass" to "M16.6 20A9.5 9.5 0 1121.3 11M17.6 7.6l3.8 3.4 1.3-4.6M9 11.4h6v5.2H9zM10.2 11.4V10a1.8 1.8 0 013.6 0v1.4",
    // header family: thin line, one stroke, like SF Symbols / Material Symbols Outlined
    "bell" to "M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9M13.73 21a2 2 0 0 1-3.46 0",
    "settings" to "M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 0 1 0 2.83 2 2 0 0 1-2.83 0l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 0 1-2 2 2 2 0 0 1-2-2v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 0 1-2.83 0 2 2 0 0 1 0-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 0 1-2-2 2 2 0 0 1 2-2h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 0 1 0-2.83 2 2 0 0 1 2.83 0l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 0 1 2-2 2 2 0 0 1 2 2v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 0 1 2.83 0 2 2 0 0 1 0 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 0 1 2 2 2 2 0 0 1-2 2h-.09a1.65 1.65 0 0 0-1.51 1z",
    "account" to "M12 21a9 9 0 100-18 9 9 0 000 18zM12 12.5a3.2 3.2 0 100-6.4 3.2 3.2 0 000 6.4zM6 18.2c1.2-2.4 3.4-3.3 6-3.3s4.8.9 6 3.3",
    "more" to "M12 4.5a1.3 1.3 0 110 2.6 1.3 1.3 0 010-2.6zM12 10.7a1.3 1.3 0 110 2.6 1.3 1.3 0 010-2.6zM12 16.9a1.3 1.3 0 110 2.6 1.3 1.3 0 010-2.6z",
    "add" to "M12 5v14M5 12h14",
    // ticket
    "ticket" to "M4 8a2 2 0 002-2h12a2 2 0 002 2v2a2 2 0 000 4v2a2 2 0 00-2 2H6a2 2 0 00-2-2v-2a2 2 0 000-4V8zM14 6v12",
    // closed / done: circle with a check
    "done" to "M12 21a9 9 0 100-18 9 9 0 000 18zM8 12.2l2.8 2.8L16 9.5",
    // reopened: circular arrow
    "undo" to "M5 12a7 7 0 107-7H8M8 2.5L5 5.5 8 8.5",
)

private val cache = HashMap<String, ImageVector>()

/** Tabler Icons first (generated, MIT), then the few of our own (e.g. bypass). */
internal fun svgIcon(name: String?): ImageVector? {
    val key = name ?: return null
    val paths = generatedIconPaths[key] ?: svgPaths[key]?.let { listOf(it) } ?: return null
    return cache.getOrPut(key) {
        val b = ImageVector.Builder(key, 24.dp, 24.dp, 24f, 24f)
        for (d in paths) {
            b.addPath(
                pathData = PathParser().parsePathString(d).toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        b.build()
    }
}
