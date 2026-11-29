package org.olcbox.app.ui.sdui

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import multiplatform_app.sharedui.generated.resources.Res
import org.olcbox.app.data.datasource.createProxyHttpClient
import org.olcbox.app.ui.splash.SplashDisk

/**
 * Screens published on the sites (public/app/ui/<screen>.json). The app draws, in this order:
 * the last valid download (if its rev is newer), else the copy bundled in the app. Offline works
 * from the disk copy; nothing here can leave the app without a screen.
 */
internal object SduiRemote {
    // imba.live is not reachable from Russia, so imba.run goes first; the other is a mirror.
    private val BASES = listOf("https://imba.run/app/ui/", "https://imba.live/app/ui/")

    private fun safe(screen: String) = screen.length in 2..32 && screen.all { it.isLetterOrDigit() || it == '_' }
    private fun diskName(screen: String) = "sdui_$screen.json"

    private suspend fun bundled(screen: String): SduiScreen? = runCatching {
        Res.readBytes("files/ui/$screen.json").decodeToString()
    }.getOrNull()?.let { SduiSchema.parse(it, screen) }

    private fun cached(screen: String): SduiScreen? =
        SplashDisk.read(diskName(screen))?.decodeToString()?.let { SduiSchema.parse(it, screen) }

    /** The screen to draw right now; null only if even the bundled copy is unreadable (then the old layout is used). */
    suspend fun current(screen: String): SduiScreen? {
        if (!safe(screen)) return null
        val b = bundled(screen)
        val c = cached(screen)
        return if (c != null && (b == null || c.rev > b.rev)) c else b
    }

    /** Downloads the screen (ETag, so unchanged files cost a 304). Invalid files are never stored. */
    suspend fun refresh(screen: String) {
        if (!safe(screen)) return
        val client = runCatching { createProxyHttpClient(requestTimeoutMs = 15_000, socketTimeoutMs = 15_000) }.getOrNull() ?: return
        try {
            for (base in BASES) {
                val etagName = "${diskName(screen)}.etag"
                val etag = SplashDisk.read(etagName)?.decodeToString()
                val ok = runCatching {
                    // a file made for this engine (<screen>.e2.json) wins over the plain one, which stays valid for older apps
                    var r = client.get("$base$screen.e${SduiSchema.SUPPORTED}.json") {
                        if (etag != null && cached(screen) != null) header(HttpHeaders.IfNoneMatch, etag)
                    }
                    if (r.status != HttpStatusCode.NotModified && !r.status.isSuccess()) {
                        r = client.get("$base$screen.json") {
                            if (etag != null && cached(screen) != null) header(HttpHeaders.IfNoneMatch, etag)
                        }
                    }
                    if (r.status == HttpStatusCode.NotModified) return@runCatching true
                    if (!r.status.isSuccess()) return@runCatching false
                    val bytes = r.bodyAsBytes()
                    if (bytes.isEmpty() || bytes.size > SduiSchema.MAX_CHARS * 4) return@runCatching false
                    if (SduiSchema.parse(bytes.decodeToString(), screen) == null) return@runCatching false
                    SplashDisk.write(diskName(screen), bytes)
                    r.headers[HttpHeaders.ETag]?.let { SplashDisk.write(etagName, it.encodeToByteArray()) }
                    true
                }.getOrDefault(false)
                if (ok) return
            }
        } finally {
            runCatching { client.close() }
        }
    }
}
