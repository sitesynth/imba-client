package org.olcbox.app.vpn.desktop

import java.util.prefs.Preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.olcbox.app.remote.AppConfig

/**
 * АнтиБС on the desktop: the Mac counterpart of Android's VkCallAuthActivity flow.
 *
 * The WDTT core first asks our server for TURN credentials (our own OK/VK accounts). When it has none,
 * the core (account mode) asks the host for the user's own sign-in: with an OK sign-in (Settings →
 * АнтиБС → «Войти в OK») we hand it the OK call token, else with a VK sign-in the VK user token — both
 * read from the saved cookies, no window — and the core joins the call with it. Every URL and text comes from
 * config.json "antibs" ([AppConfig.antibs]); the values here are only the offline defaults.
 */
internal object DesktopVkAuth {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var listener: Job? = null
    private val prefs: Preferences = Preferences.userRoot().node("imba/antibs")

    private val _cookieExpiryMs = MutableStateFlow(prefs.getLong(KEY_EXPIRY, 0L))
    /** When the saved VK sign-in is assumed to expire (ms since epoch); 0 = never signed in. */
    val cookieExpiryMs: StateFlow<Long> = _cookieExpiryMs

    private val _okExpiryMs = MutableStateFlow(prefs.getLong(KEY_OK_EXPIRY, 0L))
    /** Same for the OK sign-in (Settings → АнтиБС → «Войти в OK»). */
    val okExpiryMs: StateFlow<Long> = _okExpiryMs

    /** Why the last VK window failed (shown instead of a bare GETCONF error), or null. */
    @Volatile var lastFailure: String? = null
        private set

    val isAvailable: Boolean get() = MacTunnel.vkWebAvailable

    private fun cfg(key: String, default: String) = AppConfig.antibs(key, default)

    /** Starts answering the core's VK-login requests (call with the WDTT core start). */
    @Volatile private var noticeShown = false

    fun startListening() {
        lastFailure = null
        noticeShown = false
        if (listener?.isActive == true) return
        listener = scope.launch {
            while (isActive) {
                val link = runCatching { YpTunCore.wdttTakeVKAuth(1000) }
                    .getOrElse { delay(1000); null }
                if (link.isNullOrBlank()) continue
                answer(link.trim())
            }
        }
    }

    fun stopListening() {
        listener?.cancel()
        listener = null
        runCatching { MacTunnel.vkWebClose() }
    }

    private suspend fun answer(link: String) {
        if (!isAvailable) {
            push(link, "error:VK login window is not available on this platform")
            return
        }
        // The user's OK sign-in first: the core joins the OK call with its call token.
        if (_okExpiryMs.value > System.currentTimeMillis()) {
            if (MacTunnel.vkWebToken(okTokenRequest().toString())) {
                val outcome = awaitOutcome(60_000L)
                if (outcome != null && outcome.startsWith("token:")) {
                    lastFailure = null
                    push(link, "oktoken:" + outcome.removePrefix("token:"))
                    return
                }
                if (outcome == "login_required") setOkExpiry(0L)
            }
        }
        // No VK sign-in yet (or it expired): no window during a connect — the user signs in from
        // Settings → АнтиБС when the message asks for it.
        if (_cookieExpiryMs.value <= System.currentTimeMillis()) {
            fail(link, "VK login required", cfg("msg_auth_only",
                "Сервер не выдал доступ к звонку. Войди в VK или OK: Настройки → АнтиБС."))
            return
        }
        // The VK user token from the saved VK cookies (no window); the core joins the call with it.
        val req = buildJsonObject {
            put("url", cfg("web_token_url", "https://login.vk.ru/?act=web_token"))
            put("body", cfg("web_token_body", "version=1&app_id=7879029"))
            put("origin", cfg("web_token_origin", "https://m.vk.ru"))
        }
        if (!MacTunnel.vkWebToken(req.toString())) {
            push(link, "error:VK token request failed")
            return
        }
        val outcome = awaitOutcome(60_000L)
        when {
            outcome != null && outcome.startsWith("token:") -> {
                lastFailure = null
                push(link, "vktoken:" + outcome.removePrefix("token:"))
            }
            outcome == "login_required" -> {
                _cookieExpiryMs.value = 0L
                prefs.putLong(KEY_EXPIRY, 0L)
                fail(link, "VK login required", cfg("msg_auth_only",
                    "Сервер не выдал доступ к звонку. Войди в VK или OK: Настройки → АнтиБС."))
            }
            else -> fail(link, outcome ?: "VK token timeout", null)
        }
    }

    /** Settings check: is a VK token still issued for the saved cookies? If not, the card shows «Не активны». */
    fun check() {
        if (!isAvailable) return
        if (_okExpiryMs.value > 0L) scope.launch {
            if (!MacTunnel.vkWebToken(okTokenRequest().toString())) return@launch
            if (awaitOutcome(30_000L) == "login_required") setOkExpiry(0L)
        }
        if (_cookieExpiryMs.value <= 0L) return
        scope.launch {
            if (!MacTunnel.vkWebToken("{}")) return@launch
            if (awaitOutcome(30_000L) == "login_required") {
                _cookieExpiryMs.value = 0L
                prefs.putLong(KEY_EXPIRY, 0L)
            }
        }
    }

    /** Settings → АнтиБС → «Войти в VK» / «Обновить VK-куки». */
    fun login() {
        if (!isAvailable) return
        scope.launch {
            val url = cfg("vk_login_url", "https://m.vk.ru/login")
            if (!MacTunnel.vkWebOpen(windowOptions("login", url).toString())) return@launch
            val outcome = awaitOutcome() ?: return@launch
            if (outcome.startsWith("login_done")) {
                saveExpiry(outcome.substringAfter(':', "").toLongOrNull() ?: 0L)
                check()
            }
        }
    }

    /** Settings → АнтиБС → «Выйти из VK»: drops the saved VK cookies, so the next sign-in can be another account. */
    fun logout() {
        MacTunnel.vkWebClearCookies()
        prefs.putLong(KEY_EXPIRY, 0L)
        runCatching { prefs.flush() }
        _cookieExpiryMs.value = 0L
    }

    /** Settings → АнтиБС → «Войти в OK»: the OK window; signed in once ok.ru issues a call token. */
    fun okLogin() {
        if (!isAvailable) return
        scope.launch {
            val url = cfg("ok_login_url", "https://ok.ru/")
            val opts = buildJsonObject {
                put("mode", "login")
                put("url", url)
                put("title", cfg("title_ok_login", "Вход в OK"))
                put("status_text", cfg("status_text", "Подключение…"))
                put("done_text", cfg("done_text", "Готово"))
                cfg("user_agent", "").takeIf { it.isNotBlank() }?.let { put("user_agent", it) }
                put("probe", okTokenRequest())
            }
            if (!MacTunnel.vkWebOpen(opts.toString())) return@launch
            val outcome = awaitOutcome() ?: return@launch
            if (outcome.startsWith("login_done")) {
                val days = (cfg("ok_cookie_days", "30").toDoubleOrNull() ?: 30.0).coerceIn(0.1, 365.0)
                setOkExpiry(System.currentTimeMillis() + (days * 24 * 60 * 60 * 1000).toLong())
            }
        }
    }

    /** Settings → АнтиБС → «Выйти из OK». */
    fun okLogout() {
        MacTunnel.vkWebClearSiteCookies("ok.ru")
        setOkExpiry(0L)
    }

    private fun okTokenRequest() = buildJsonObject {
        put("url", cfg("ok_token_url", "https://ok.ru/web-api/v2/videochat/getCallToken"))
        put("body", cfg("ok_token_body", "{}"))
        put("origin", "https://ok.ru")
        put("content_type", "application/json")
    }

    private fun setOkExpiry(until: Long) {
        prefs.putLong(KEY_OK_EXPIRY, until)
        runCatching { prefs.flush() }
        _okExpiryMs.value = until
    }

    private suspend fun awaitOutcome(limitMs: Long = 10 * 60 * 1000L): String? {
        var waited = 0L
        while (waited < limitMs) {
            MacTunnel.vkWebPoll()?.let { return it }
            delay(300); waited += 300
        }
        MacTunnel.vkWebClose()
        return null
    }

    private fun windowOptions(mode: String, url: String) = buildJsonObject {
        put("mode", mode)
        put("url", url)
        put("title", cfg("title_login", "Вход в VK"))
        put("status_text", cfg("status_text", "Подключение к VK…"))
        put("done_text", cfg("done_text", "Готово"))
        cfg("user_agent", "").takeIf { it.isNotBlank() }?.let { put("user_agent", it) }
        cfg("session_cookies", "").takeIf { it.isNotBlank() }?.let { m ->
            put("session_cookies", JsonArray(m.split(',').map { JsonPrimitive(it.trim()) }.filter { it.content.isNotEmpty() }))
        }
        cfg("login_markers", "").takeIf { it.isNotBlank() }?.let { m ->
            put("login_markers", JsonArray(m.split(',').map { JsonPrimitive(it.trim()) }.filter { it.content.isNotEmpty() }))
        }
    }

    private fun fail(link: String, reason: String, notice: String?) {
        lastFailure = notice ?: "WDTT: вход в звонок VK не удался ($reason)"
        // The core retries; show the message once per connect, not on every retry.
        if (notice != null && !noticeShown) {
            noticeShown = true
            org.olcbox.app.ui.auth.ImbaAuth.notices.tryEmit(notice)
        }
        push(link, "error:$reason")
    }

    private fun push(link: String, tail: String) = runCatching { YpTunCore.wdttPushTurnCreds("$link|$tail") }

    /** [cookieUntilMs] is the VK session cookie's own expiry; 0 = unknown, then `cookie_days` from now. */
    private fun saveExpiry(cookieUntilMs: Long) {
        val days = (cfg("cookie_days", "7").toDoubleOrNull() ?: 7.0).coerceIn(0.1, 90.0)
        val until = cookieUntilMs.takeIf { it > System.currentTimeMillis() }
            ?: (System.currentTimeMillis() + (days * 24 * 60 * 60 * 1000).toLong())
        prefs.putLong(KEY_EXPIRY, until)
        runCatching { prefs.flush() }
        _cookieExpiryMs.value = until
    }

    private const val KEY_EXPIRY = "vk_cookie_expiry"
    private const val KEY_OK_EXPIRY = "ok_cookie_expiry"
}
