package org.olcbox.app.ui.sdui

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import io.github.alexzhirkevich.compottie.Compottie
import io.github.alexzhirkevich.compottie.LottieCompositionSpec
import io.github.alexzhirkevich.compottie.animateLottieCompositionAsState
import io.github.alexzhirkevich.compottie.rememberLottieComposition
import io.github.alexzhirkevich.compottie.rememberLottiePainter
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import org.olcbox.app.data.datasource.createProxyHttpClient

/** Animation files of the site (imba.run/lottie/<name>.json), downloaded once per run. Only plain names are accepted. */
private object SduiLottieStore {
    private val cache = HashMap<String, String?>()

    suspend fun load(name: String): String? {
        if (name.length !in 1..40 || !name.all { it.isLetterOrDigit() || it == '-' || it == '_' }) return null
        if (cache.containsKey(name)) return cache[name]
        val text = runCatching {
            val client = createProxyHttpClient(requestTimeoutMs = 20_000, socketTimeoutMs = 20_000)
            listOf("https://imba.run", "https://imba.live").firstNotNullOfOrNull { base ->
                runCatching {
                    val r = client.get("$base/lottie/$name.json")
                    r.takeIf { it.status.isSuccess() }?.bodyAsText()?.takeIf { it.length < 2_000_000 && "\"layers\"" in it }
                }.getOrNull()
            }
        }.getOrNull()
        cache[name] = text
        return text
    }
}

/** `lottie` node: [name] is the file name without .json; size and loop come from the node. */
@Composable
internal fun SduiLottieView(name: String, loop: Boolean, modifier: Modifier) {
    val text by produceState<String?>(null, name) { value = SduiLottieStore.load(name) }
    val json = text ?: return
    val composition by rememberLottieComposition(json.length, name) { LottieCompositionSpec.JsonString(json) }
    val progress by animateLottieCompositionAsState(composition, iterations = if (loop) Compottie.IterateForever else 1)
    Image(painter = rememberLottiePainter(composition, { progress }), contentDescription = null, modifier = modifier)
}
