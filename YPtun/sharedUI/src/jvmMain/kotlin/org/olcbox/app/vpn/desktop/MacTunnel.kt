package org.olcbox.app.vpn.desktop

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.olcbox.app.desktop.DesktopOs
import org.olcbox.app.desktop.DesktopPaths
import java.io.File
import kotlin.concurrent.thread

/** JNA mapping of `libimbatun.dylib` (macos-tunnel/Sources/ImbaTunLib) — see that file for the contract. */
internal interface ImbaTunLib : Library {
    fun imba_tun_probe(): Int
    fun imba_tun_activate(): Int
    fun imba_tun_activation_state(): Int
    fun imba_tun_start(json: String): Int
    fun imba_tun_stop()
    fun imba_tun_status(): Int
    fun imba_tun_uninstall()
    fun imba_tun_last_error(): Pointer?
    fun imba_tun_free(p: Pointer?)
    fun imba_vkweb_open(json: String): Int
    fun imba_vkweb_poll(): Pointer?
    fun imba_vkweb_close()
    fun imba_vkweb_clear_cookies()
    fun imba_vkweb_clear_site_cookies(sites: String)
    fun imba_vkweb_token(json: String): Int
    fun imba_radio_open(json: String)
    fun imba_radio_state(): Pointer?
    fun imba_radio_control(cmd: String)
}

/**
 * The macOS system tunnel: a Network Extension (system extension, Developer ID) that owns the utun and
 * runs hev-socks5-tunnel into the SOCKS5 of the cores that keep running in THIS process — the same
 * topology as the Linux/Windows tunnel, with the privileged part replaced by the extension.
 *
 * Everything degrades to "not available" (and the app stays in proxy mode) when the app is not the
 * signed IMBA.app with the extension embedded — a dev run, an old build, a missing dylib.
 */
internal object MacTunnel {
    enum class Phase { Unavailable, NotInstalled, Ready }

    enum class Activation { Idle, WaitingForApproval, Finishing, Done, Failed }

    private val lib: ImbaTunLib? by lazy {
        if (DesktopPaths.os != DesktopOs.MacOS) return@lazy null
        runCatching {
            val file = dylibFile() ?: return@runCatching null
            Native.load(file.absolutePath, ImbaTunLib::class.java)
        }.onFailure { println("MacTunnel: libimbatun is not available: ${it.message}") }.getOrNull()
    }

    /** `IMBA.app/Contents/Frameworks/libimbatun.dylib`, found from the launcher path (or -Dimba.tun.dylib=). */
    private fun dylibFile(): File? {
        System.getProperty("imba.tun.dylib")?.let { return File(it).takeIf(File::isFile) }
        val launcher = ProcessHandle.current().info().command().orElse(null) ?: return null
        // …/IMBA.app/Contents/MacOS/IMBA
        val contents = File(launcher).canonicalFile.parentFile?.parentFile ?: return null
        return File(contents, "Frameworks/libimbatun.dylib").takeIf(File::isFile)
    }

    /** The АнтиБС VK window (WebKit) lives in the same dylib; false on an old dylib or off macOS. */
    val vkWebAvailable: Boolean get() = lib != null

    fun vkWebOpen(json: String): Boolean = runCatching { lib?.imba_vkweb_open(json) == 0 }.getOrDefault(false)

    fun vkWebPoll(): String? {
        val l = lib ?: return null
        val p = runCatching { l.imba_vkweb_poll() }.getOrNull() ?: return null
        return try { p.getString(0, "UTF-8") } finally { l.imba_tun_free(p) }
    }

    fun vkWebToken(json: String): Boolean = runCatching { lib?.imba_vkweb_token(json) == 0 }.getOrDefault(false)

    fun vkWebClose() { runCatching { lib?.imba_vkweb_close() } }

    fun vkWebClearCookies() { runCatching { lib?.imba_vkweb_clear_cookies() } }

    /** Drops the cookies of the comma-separated [sites] (OK sign-out); a no-op on an older dylib. */
    fun vkWebClearSiteCookies(sites: String) { runCatching { lib?.imba_vkweb_clear_site_cookies(sites) } }

    /** The radio window (Radio.swift); false on a dylib built before it. */
    val radioAvailable: Boolean by lazy {
        lib != null && runCatching { com.sun.jna.NativeLibrary.getInstance(dylibFile()!!.absolutePath).getFunction("imba_radio_open") }.isSuccess
    }

    fun radioOpen(json: String) { runCatching { lib?.imba_radio_open(json) } }

    fun radioState(): String? {
        val l = lib ?: return null
        val p = runCatching { l.imba_radio_state() }.getOrNull() ?: return null
        return try { p.getString(0, "UTF-8") } finally { l.imba_tun_free(p) }
    }

    fun radioControl(cmd: String) { runCatching { lib?.imba_radio_control(cmd) } }

    /** Cheap: is this process able to install the tunnel at all (no system call). */
    val isSupported: Boolean get() = lib != null

    @Volatile private var cachedPhase: Phase? = null

    /** Blocking (≤ a few seconds): asks the system whether the extension's VPN configuration exists. */
    fun probe(): Phase {
        val l = lib ?: return Phase.Unavailable
        val phase = runCatching {
            when (l.imba_tun_probe()) {
                2 -> Phase.Ready
                1 -> Phase.NotInstalled
                else -> Phase.Unavailable
            }
        }.getOrDefault(Phase.Unavailable)
        cachedPhase = phase
        return phase
    }

    /** True once the extension is installed AND the user approved it (checked at most once per call of [probe]). */
    fun isReady(): Boolean = (cachedPhase ?: probe()) == Phase.Ready

    /** Submits the install request; macOS then shows its own approval dialogs. Poll [activation]. */
    fun beginActivation(): Boolean = runCatching { lib?.imba_tun_activate() == 0 }.getOrDefault(false)

    fun activation(): Activation = when (runCatching { lib?.imba_tun_activation_state() }.getOrNull()) {
        1 -> Activation.WaitingForApproval
        2 -> Activation.Finishing
        3 -> Activation.Done
        -1 -> Activation.Failed
        else -> Activation.Idle
    }

    /** Text of the last failure ("" when none). */
    fun lastError(): String {
        val l = lib ?: return ""
        val p = runCatching { l.imba_tun_last_error() }.getOrNull() ?: return ""
        return try { p.getString(0, "UTF-8") } finally { l.imba_tun_free(p) }
    }

    /**
     * Installs the extension in the background and reports progress through [onDone] (success flag,
     * error text). Used by the mode switch: the first time the user picks «Туннель» macOS asks for approval.
     */
    fun install(onDone: (Boolean, String) -> Unit) {
        if (!beginActivation()) { onDone(false, lastError().ifBlank { "Расширение недоступно в этой сборке" }); return }
        thread(name = "mac-tunnel-install", isDaemon = true) {
            val deadline = System.currentTimeMillis() + INSTALL_TIMEOUT_MS
            while (System.currentTimeMillis() < deadline) {
                when (activation()) {
                    Activation.Done -> { cachedPhase = Phase.Ready; onDone(true, ""); return@thread }
                    Activation.Failed -> { onDone(false, lastError().ifBlank { "Не удалось установить расширение" }); return@thread }
                    else -> Thread.sleep(500)
                }
            }
            onDone(false, "Расширение не одобрено в Системных настройках (Конфиденциальность и безопасность)")
        }
    }

    @Volatile private var activatedThisLaunch = false

    /**
     * True until the activation request went through once in this process. An existing VPN configuration
     * alone is not enough: after an app update the system keeps running the OLD extension until the app
     * submits an activation request (same version → finishes at once, no dialog; newer → replaced).
     */
    fun needsActivation(): Boolean = isSupported && !activatedThisLaunch

    /** Suspending [install]: null once the extension is installed and approved, else the error text. */
    suspend fun ensureInstalled(timeoutMs: Long = INSTALL_TIMEOUT_MS): String? {
        if (activatedThisLaunch && isReady()) return null
        // Wrapped in Result so that a successful null is not mistaken for withTimeoutOrNull's timeout.
        val outcome: Result<String?>? = kotlinx.coroutines.withTimeoutOrNull(timeoutMs) {
            kotlinx.coroutines.suspendCancellableCoroutine<Result<String?>> { cont ->
                install { ok, error -> if (cont.isActive) cont.resumeWith(Result.success(Result.success(if (ok) null else error))) }
            }
        }
        val error = if (outcome == null) "Система не ответила на запрос активации расширения" else outcome.getOrNull()
        if (error == null) activatedThisLaunch = true
        return error
    }

    /**
     * Brings the tunnel up. [excludedRoutes]: IPv4 addresses/CIDRs that must stay out of the tunnel (the
     * VPN servers' addresses, LAN ranges) — what the Linux tunnel gets as its bypass prefixes.
     * Throws with a user-readable message on failure.
     */
    suspend fun start(
        socksPort: Int,
        socksUsername: String,
        socksPassword: String,
        excludedRoutes: List<String>,
        bypassLan: Boolean,
        udpOverTcp: Boolean,
        ipv6: Boolean,
        mtu: Int = MTU,
    ) = withContext(Dispatchers.IO) {
        val l = lib ?: error("Системное расширение недоступно в этой сборке")
        val json = JsonObject(
            mapOf(
                "socksPort" to JsonPrimitive(socksPort),
                "socksUser" to JsonPrimitive(socksUsername),
                "socksPass" to JsonPrimitive(socksPassword),
                "mtu" to JsonPrimitive(mtu),
                "udpOverTcp" to JsonPrimitive(udpOverTcp),
                "ipv6" to JsonPrimitive(ipv6),
                "bypassLan" to JsonPrimitive(bypassLan),
                "excludedRoutes" to JsonArray(excludedRoutes.map(::JsonPrimitive)),
            )
        ).toString()
        if (l.imba_tun_start(json) != 0) {
            error(lastError().ifBlank { "Не удалось поднять системный туннель" })
        }
    }

    /** NEVPNStatus: 3 = connected, 2 = connecting, 4 = reasserting. */
    fun isConnected(): Boolean = runCatching { lib?.imba_tun_status() == 3 }.getOrDefault(false)

    suspend fun stop() = withContext(Dispatchers.IO) { runCatching { lib?.imba_tun_stop() } }

    /** Removes the VPN configuration and the extension (settings → «Удалить туннель»). */
    fun uninstall() {
        runCatching { lib?.imba_tun_uninstall() }
        cachedPhase = Phase.NotInstalled
    }

    const val MTU = 1500
    private const val INSTALL_TIMEOUT_MS = 10 * 60_000L
}
