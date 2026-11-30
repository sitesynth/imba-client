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
/** Our own stroke icons (24x24, 1.75 stroke): the ones Material Symbols has no good symbol for. */
private val svgPaths = mapOf(
    // bypass blocks («БС»): a padlock inside a circular arrow
    "bypass" to "M16.6 20A9.5 9.5 0 1121.3 11M17.6 7.6l3.8 3.4 1.3-4.6M9 11.4h6v5.2H9zM10.2 11.4V10a1.8 1.8 0 013.6 0v1.4",
)

private val cache = HashMap<String, ImageVector>()

/**
 * Material Symbols (Outlined 300) generated into SduiIconsMaterial.kt: filled shapes on a 960 grid whose origin is
 * (0,-960); then our own few stroke icons. Black by default, the Icon's tint recolors them.
 */
internal fun svgIcon(name: String?): ImageVector? {
    val key = name ?: return null
    // an icon from the app config (path data) wins over the built-in one; it is cached under its own hash
    val remote = org.olcbox.app.remote.AppConfig.data.icons[key]
        ?.takeIf { it.length < 8_000 && runCatching { PathParser().parsePathString(it).toNodes() }.isSuccess }   // a broken path never reaches the screen
    val cacheKey = if (remote != null) key + "@" + remote.hashCode() else key
    cache[cacheKey]?.let { return it }
    val material = remote ?: generatedIconPaths[key]
    val built = if (material != null) {
        ImageVector.Builder(key, 24.dp, 24.dp, 960f, 960f)
            .addGroup(translationY = 960f)
            .addPath(pathData = PathParser().parsePathString(material).toNodes(), fill = SolidColor(Color.Black))
            .clearGroup()
            .build()
    } else {
        val d = svgPaths[key]
            // the icon set arrives with config.json: until it is read, draw nothing (never null, callers use !!)
            ?: return if (!org.olcbox.app.remote.AppConfig.loaded) ImageVector.Builder("blank", 24.dp, 24.dp, 24f, 24f).build() else null
        ImageVector.Builder(key, 24.dp, 24.dp, 24f, 24f)
            .addPath(
                pathData = PathParser().parsePathString(d).toNodes(),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            .build()
    }
    cache[cacheKey] = built
    return built
}

/** An icon that never fails: blank when the config does not have [name] (screens must not crash on a missing icon). */
internal fun svgIconOrBlank(name: String): ImageVector = svgIcon(name) ?: ImageVector.Builder("blank", 24.dp, 24.dp, 24f, 24f).build()
