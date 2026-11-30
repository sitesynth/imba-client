package org.olcbox.app.remote

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.olcbox.app.data.datasource.createProxyHttpClient
import org.olcbox.app.ui.splash.SplashDisk

@Serializable
internal data class RuRulesData(val rev: Long = 0, val domain_suffix: List<String> = emptyList())

/**
 * Russian services that must go DIRECT, our own list (built daily on the server, see scripts/ru-rules/build.py)
 * on top of the public geoip-ru / geosite-ru sets. It is stored on disk as the last valid download and is put INTO
 * the sing-box config as plain domain rules, so a missing file or a failed download can never stop the VPN from
 * starting (a remote rule-set that fails its first download aborts the whole core).
 * Addresses are tried in order: imba.run first (imba.live is on Vercel, blocked in Russia), then the mirrors from
 * config.json links "rules_mirrors" (comma separated, e.g. a Google Cloud Storage object).
 */
internal object RuRules {
    private const val DISK = "ru_direct.json"
    private const val MAX_BYTES = 3_000_000
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val DEFAULT_URLS = listOf("https://imba.run/app/rules/ru-direct.json")

    private fun parse(bytes: ByteArray): RuRulesData? =
        if (bytes.isEmpty() || bytes.size > MAX_BYTES) null
        else runCatching { json.decodeFromString<RuRulesData>(bytes.decodeToString()) }.getOrNull()?.takeIf { it.domain_suffix.size >= 500 }

    /** Domains for the config builder (read from disk each time: the VPN service may run in another process). */
    fun domains(): List<String> = SplashDisk.read(DISK)?.let(::parse)?.domain_suffix.orEmpty()

    private fun urls(): List<String> {
        val extra = AppConfig.data.links["rules_mirrors"].orEmpty().split(',').map { it.trim() }.filter { it.startsWith("https://") }
        return DEFAULT_URLS + extra
    }

    suspend fun refresh() {
        val client = runCatching { createProxyHttpClient(requestTimeoutMs = 20_000, socketTimeoutMs = 20_000) }.getOrNull() ?: return
        try {
            val etag = SplashDisk.read("$DISK.etag")?.decodeToString()
            for (url in urls()) {
                val ok = runCatching {
                    val r = client.get(url) { if (etag != null && domains().isNotEmpty()) header(HttpHeaders.IfNoneMatch, etag) }
                    if (r.status == HttpStatusCode.NotModified) return@runCatching true
                    if (!r.status.isSuccess()) return@runCatching false
                    val bytes = r.bodyAsBytes()
                    val data = parse(bytes) ?: return@runCatching false
                    val have = SplashDisk.read(DISK)?.let(::parse)?.rev ?: 0L
                    if (data.rev >= have) {
                        SplashDisk.write(DISK, bytes)
                        r.headers[HttpHeaders.ETag]?.let { SplashDisk.write("$DISK.etag", it.encodeToByteArray()) }
                    }
                    true
                }.getOrDefault(false)
                if (ok) return
            }
        } finally {
            runCatching { client.close() }
        }
    }
}
