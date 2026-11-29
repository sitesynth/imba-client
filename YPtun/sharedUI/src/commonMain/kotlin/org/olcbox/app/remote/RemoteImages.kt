package org.olcbox.app.remote

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.isSuccess
import multiplatform_app.sharedui.generated.resources.Res
import org.olcbox.app.data.datasource.createProxyHttpClient
import org.olcbox.app.ui.splash.SplashDisk

/**
 * Pictures of the screens (flags, city symbols) live on the site: imba.run/app/img/<path> (imba.live is the mirror).
 * Order: the copy downloaded for the current revision (config number "img_rev"), else download it, else the copy
 * bundled in the app. Changing a picture on the site + raising img_rev in config.json replaces it everywhere
 * without a new build.
 */
internal object RemoteImages {
    private val BASES = listOf("https://imba.run/app/img/", "https://imba.live/app/img/")
    private var client: HttpClient? = null

    private fun safe(rel: String) = rel.length in 3..64 && rel.all { it.isLetterOrDigit() || it in "_-./" } && ".." !in rel

    suspend fun bytes(rel: String): ByteArray? {
        if (!safe(rel)) return null
        val rev = AppConfig.number("img_rev", 1.0).toInt()
        val disk = "img_r${rev}_" + rel.replace('/', '_')
        SplashDisk.read(disk)?.takeIf { it.isNotEmpty() }?.let { return it }
        val fetched = runCatching {
            val c = client ?: createProxyHttpClient(requestTimeoutMs = 10_000, socketTimeoutMs = 10_000).also { client = it }
            BASES.firstNotNullOfOrNull { base ->
                runCatching {
                    val r = c.get(base + rel)
                    r.takeIf { it.status.isSuccess() }?.bodyAsBytes()?.takeIf { it.isNotEmpty() && it.size < 300_000 }
                }.getOrNull()
            }
        }.getOrNull()
        if (fetched != null) {
            SplashDisk.write(disk, fetched)
            return fetched
        }
        return runCatching { Res.readBytes("files/$rel") }.getOrNull()
    }
}
