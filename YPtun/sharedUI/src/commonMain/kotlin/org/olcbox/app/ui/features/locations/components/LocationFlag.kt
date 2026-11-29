package org.olcbox.app.ui.features.locations.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import multiplatform_app.sharedui.generated.resources.Res
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.olcbox.app.ui.sdui.CityIcons

/** ISO code ("pt") from the flag emoji in a server name (🇵🇹 = two regional indicator letters). */
internal fun flagCode(emoji: String): String? {
    val cps = ArrayList<Int>()
    var i = 0
    while (i < emoji.length) {
        val c = emoji[i]
        if (c.isHighSurrogate() && i + 1 < emoji.length) {
            cps += ((c.code - 0xD800) shl 10) + (emoji[i + 1].code - 0xDC00) + 0x10000
            i += 2
        } else {
            cps += c.code
            i++
        }
    }
    val letters = cps.filter { it in 0x1F1E6..0x1F1FF }
    if (letters.size < 2) return null
    return "${'a' + (letters[0] - 0x1F1E6)}${'a' + (letters[1] - 0x1F1E6)}"
}

private val flagCache = HashMap<String, ImageBitmap>()

/**
 * Picture in front of a server name: the city's own icon when the site's icons.json has one, else the
 * country flag (bundled flag-icons, MIT), else the emoji as text. Desktop fonts draw no flag emoji at all.
 */
@Composable
internal fun LocationFlag(emoji: String, name: String, height: Int = 21) {
    val cityUrl = CityIcons.urlFor(name)
    if (cityUrl != null) {
        val city = org.olcbox.app.ui.sdui.rememberRemoteBitmap(cityUrl)
        if (city != null) {
            Image(city, contentDescription = null, modifier = Modifier.size((height * 4 / 3).dp, (height * 4 / 3).dp), contentScale = ContentScale.Fit)
            return
        }
    }
    val code = remember(emoji) { flagCode(emoji) }
    val bmp by produceState<ImageBitmap?>(code?.let { flagCache[it] }, code) {
        if (value == null && code != null) {
            value = runCatching { Res.readBytes("files/flags/$code.png").decodeToImageBitmap() }.getOrNull()
                ?.also { flagCache[code] = it }
        }
    }
    val flag = bmp
    when {
        flag != null -> {
            val shape = RoundedCornerShape(5.dp)
            Image(
                flag,
                contentDescription = null,
                modifier = Modifier.size((height * 4 / 3).dp, height.dp).clip(shape).border(1.5.dp, Color(0xFF111111), shape),
                contentScale = ContentScale.Crop,
            )
        }
        emoji.isNotEmpty() -> Text(text = emoji, fontSize = 20.sp, fontFamily = org.olcbox.app.ui.theme.emojiFontFamily())
    }
}
