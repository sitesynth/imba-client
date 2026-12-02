package org.olcbox.app.remote

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import multiplatform_app.sharedui.generated.resources.Res
import org.olcbox.app.data.datasource.createProxyHttpClient
import org.olcbox.app.ui.sdui.SduiNode
import org.olcbox.app.ui.sdui.sduiUrlAllowed
import org.olcbox.app.ui.splash.SplashDisk

/**
 * One settings file for the whole app, published at imba.run/app/config.json (imba.live is the mirror):
 * behaviour flags, numbers, own links, and the look of the app (colour tokens and ready-made styles that
 * screens refer to with "class"/"$token"). Every value has a default in the code, so a missing or broken
 * file changes nothing. The last valid download is kept on disk; the copy bundled in the app is the fallback.
 */
@Serializable
internal data class AppConfigData(
    val rev: Int = 0,
    val flags: Map<String, Boolean> = emptyMap(),
    val numbers: Map<String, Double> = emptyMap(),
    val links: Map<String, String> = emptyMap(),
    val theme: AppTheme = AppTheme(),
    /** Icon path data (Material Symbols 960x960 viewBox, origin (0,-960)) by icon name: replaces or adds icons without a build. */
    val icons: Map<String, String> = emptyMap(),
    /** Texts of the app by language id and key (see docs/strings-keys.json): {"ru": {"navSettings": "..."}}. */
    val strings: Map<String, Map<String, String>> = emptyMap(),
    /** Texts written in the code as «ru / en» pairs, keyed by the Russian original: {"Выход": {"ru": "...", "en": "..."}}. */
    val texts: Map<String, Map<String, String>> = emptyMap(),
    /** City symbol by a word of the server name (any language, lower case): {"берлин": "berlin"}. Checked before the built-in list. */
    val cities: Map<String, String> = emptyMap(),
    /** Named lookup tables for templates, e.g. "plan_icons": {"старт": "flag_start"}. */
    val maps: Map<String, Map<String, String>> = emptyMap(),
    /** АнтиБС: URL входа VK/OK ({hash}), cookie_days, ok_links, intercept_js, join_js, join_try_js. Read with [AppConfig.antibs]. */
    val antibs: Map<String, String> = emptyMap(),
)

@Serializable
internal data class AppTheme(
    /** Colour tokens: "$ink" in a screen resolves to colors["ink"]. */
    val colors: Map<String, String> = emptyMap(),
    /** Ready-made looks: a node with "class": "input" takes the fields it does not set itself from styles["input"]. */
    val styles: Map<String, SduiNode> = emptyMap(),
)

/** Public so the desktop and Android apps can read flags and texts; the data classes stay internal. */
object AppConfig {
    private val BASES = listOf("https://imba.run/app/", "https://imba.live/app/")
    private const val DISK = "app_config.json"
    private const val MAX_BYTES = 200_000
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Compose state: screens that read it redraw when the file has been loaded. */
    internal var data: AppConfigData by androidx.compose.runtime.mutableStateOf(AppConfigData())
        private set

    /** True once the bundled/cached config has been read: before that, icons are blank instead of missing. */
    var loaded: Boolean by androidx.compose.runtime.mutableStateOf(false)
        private set

    /** A «Russian / English» text of the code; config.json -> texts[<Russian original>] replaces it. */
    fun tr(russian: Boolean, ru: String, en: String): String {
        val o = data.texts[ru]
        return (if (russian) o?.get("ru") else o?.get("en")) ?: if (russian) ru else en
    }

    /** City symbol key for a server name from config.json "cities", or null. */
    fun cityFor(name: String): String? { val n = name.lowercase(); return data.cities.entries.firstOrNull { it.key.isNotBlank() && it.key.lowercase() in n }?.value }

    fun mapValue(map: String, key: String): String? = data.maps[map]?.get(key.trim().lowercase())

    /** All keys of a lookup table (lower case), e.g. the words of "auto_exclude". */
    fun mapKeys(map: String): Set<String> = data.maps[map]?.keys.orEmpty().filter { it.isNotBlank() }.map { it.trim().lowercase() }.toSet()

    fun flag(key: String, default: Boolean) = data.flags[key] ?: default
    fun number(key: String, default: Double) = data.numbers[key] ?: default
    /** Only https links to the project's own domains and social pages are accepted from the file. */
    fun link(key: String, default: String) = data.links[key]?.takeIf { sduiUrlAllowed(it) } ?: default

    private val antibsHosts = listOf("vk.com", "vk.ru", "ok.ru")

    /** АнтиБС value from config.json "antibs"; *_url keys are accepted only as https to VK/OK, else [default]. */
    fun antibs(key: String, default: String): String {
        val v = data.antibs[key]?.takeIf { it.isNotBlank() } ?: return default
        if (!key.endsWith("_url")) return v
        val host = v.removePrefix("https://").takeWhile { it != '/' && it != '?' && it != '#' }.lowercase()
        return if (v.startsWith("https://") && '@' !in host && ':' !in host && antibsHosts.any { host == it || host.endsWith(".$it") }) v else default
    }

    private fun parse(text: String): AppConfigData? =
        if (text.length > MAX_BYTES) null else runCatching { json.decodeFromString<AppConfigData>(text) }.getOrNull()

    /** Picks the newer of the bundled copy and the last download. Cheap; call at start. */
    internal suspend fun load() {
        val bundled = runCatching { Res.readBytes("files/config.json").decodeToString() }.getOrNull()?.let(::parse)
        val cached = SplashDisk.read(DISK)?.decodeToString()?.let(::parse)
        data = if (cached != null && (bundled == null || cached.rev > bundled.rev)) cached else bundled ?: AppConfigData()
        loaded = true
    }

    /** Downloads the file (ETag). Invalid files are never stored; the new values apply from the next start. */
    internal suspend fun refresh() {
        val client = runCatching { createProxyHttpClient(requestTimeoutMs = 15_000, socketTimeoutMs = 15_000) }.getOrNull() ?: return
        try {
            for (base in BASES) {
                val etag = SplashDisk.read("$DISK.etag")?.decodeToString()
                val ok = runCatching {
                    val r = client.get("${base}config.json") {
                        if (etag != null && SplashDisk.read(DISK)?.isNotEmpty() == true) header(HttpHeaders.IfNoneMatch, etag)
                    }
                    if (r.status == HttpStatusCode.NotModified) return@runCatching true
                    if (!r.status.isSuccess()) return@runCatching false
                    val bytes = r.bodyAsBytes()
                    if (bytes.isEmpty() || bytes.size > MAX_BYTES) return@runCatching false
                    val incoming = parse(bytes.decodeToString()) ?: return@runCatching false
                    // never replace a newer saved copy with an older one (a server that is still deploying)
                    val have = SplashDisk.read(DISK)?.decodeToString()?.let(::parse)?.rev ?: -1
                    if (incoming.rev < have) return@runCatching true
                    SplashDisk.write(DISK, bytes)
                    r.headers[HttpHeaders.ETag]?.let { SplashDisk.write("$DISK.etag", it.encodeToByteArray()) }
                    true
                }.getOrDefault(false)
                if (ok) return
            }
        } finally {
            runCatching { client.close() }
        }
    }
}

/**
 * Protects against a bad server file that makes the app fail at start: every start leaves a mark that is
 * removed after the app has stayed up for a while. If two starts in a row did not survive, every downloaded
 * file (screens, config, splash) is dropped and the copies bundled in the app are used until the next download.
 * A cleared file is an empty file: every reader treats empty as "no download".
 */
internal object BootGuard {
    private const val MARK = "keep_boot_mark"
    private val downloaded = listOf(
        "app_config.json", "app_config.json.etag", "config.json", "config.json.etag",
        "day.json", "night.json", "day_wide.json", "night_wide.json",
        "sdui_home.json", "sdui_login.json", "sdui_register.json", "sdui_cabinet.json", "sdui_tariffs.json",
        "sdui_topup.json", "sdui_esim.json", "sdui_card.json", "sdui_settings.json", "sdui_inbox.json",
    )

    /** Call once at start. */
    fun begin() {
        val failures = (SplashDisk.read(MARK)?.decodeToString()?.toIntOrNull() ?: 0) + 1
        if (failures >= 3) {                       // this start is the third one without a clean 20 s
            downloaded.forEach { SplashDisk.write(it, ByteArray(0)) }
            SplashDisk.write(MARK, "0".encodeToByteArray())
        } else {
            SplashDisk.write(MARK, failures.toString().encodeToByteArray())
        }
    }

    /** The app has been up long enough: the start counts as good. */
    fun markGood() = SplashDisk.write(MARK, "0".encodeToByteArray())
}
