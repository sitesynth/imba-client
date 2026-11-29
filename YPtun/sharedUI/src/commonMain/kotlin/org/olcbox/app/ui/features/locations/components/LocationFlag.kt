package org.olcbox.app.ui.features.locations.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.decodeToImageBitmap

/** Which bundled city symbol a server name stands for (English or Russian name); "pin" for an unknown city. */
internal fun cityKey(name: String): String {
    org.olcbox.app.remote.AppConfig.cityFor(name)?.let { return it }   // new cities come from config.json
    val n = name.lowercase()
    return when {
        "lisbon" in n || "лиссабон" in n -> "lisbon"
        "prague" in n || "прага" in n -> "prague"
        "berlin" in n || "берлин" in n -> "berlin"
        "amsterdam" in n || "амстердам" in n -> "amsterdam"
        "jacksonville" in n || "джексонвилл" in n -> "jacksonville"
        "patras" in n || "патры" in n || "πάτρα" in n -> "patras"
        "moscow" in n || "москва" in n -> "moscow"
        "tashkent" in n || "uzbek" in n || "ташкент" in n || "узбекистан" in n -> "tashkent"
        else -> "pin"
    }
}

private val cityCache = HashMap<String, ImageBitmap>()

/** Black line symbol of the server's city (our own set, drawn in the app's outline style), in front of the name. */
@Composable
internal fun CityIcon(name: String, sizeDp: Int = 28) {
    val key = cityKey(name)
    val bmp by produceState<ImageBitmap?>(cityCache[key], key) {
        if (value == null) {
            value = org.olcbox.app.remote.RemoteImages.bytes("cities/$key.png")?.let { b -> runCatching { b.decodeToImageBitmap() }.getOrNull() }
                ?.also { cityCache[key] = it }
        }
    }
    bmp?.let { Image(it, contentDescription = null, modifier = Modifier.size(sizeDp.dp), contentScale = ContentScale.Fit) }
}

private val countryCache = HashMap<String, ImageBitmap>()

/** Round colored flag with an ink ring (bundled flag-icons, MIT) for an ISO country code such as "FR". */
@Composable
internal fun CountryFlag(code: String, sizeDp: Int = 32) {
    val key = code.trim().lowercase()
    val bmp by produceState<ImageBitmap?>(countryCache[key], key) {
        if (value == null && key.length == 2) {
            value = org.olcbox.app.remote.RemoteImages.bytes("countries/$key.png")?.let { b -> runCatching { b.decodeToImageBitmap() }.getOrNull() }
                ?.also { countryCache[key] = it }
        }
    }
    bmp?.let { Image(it, contentDescription = null, modifier = Modifier.size(sizeDp.dp), contentScale = ContentScale.Fit) }
}
