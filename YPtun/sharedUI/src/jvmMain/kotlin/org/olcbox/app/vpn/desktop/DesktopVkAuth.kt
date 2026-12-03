package org.olcbox.app.vpn.desktop

import java.util.Base64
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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.olcbox.app.remote.AppConfig

/**
 * АнтиБС on the desktop: the Mac counterpart of Android's VkCallAuthActivity flow.
 *
 * OK call links are joined as a guest by the WDTT core itself. For a VK call link the core (account
 * mode) asks the host for a VK login: we open the VK window (WebKit, macOS) on the call page, which
 * signs in with the VK cookies saved by Settings → АнтиБС → «Войти в VK», and hand the intercepted
 * turn_server back to the core. Every URL, JS snippet, timeout and text comes from config.json
 * "antibs" ([AppConfig.antibs]); the values here are only the offline defaults.
 */
internal object DesktopVkAuth {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var listener: Job? = null
    private val prefs: Preferences = Preferences.userRoot().node("imba/antibs")

    private val _cookieExpiryMs = MutableStateFlow(prefs.getLong(KEY_EXPIRY, 0L))
    /** When the saved VK sign-in is assumed to expire (ms since epoch); 0 = never signed in. */
    val cookieExpiryMs: StateFlow<Long> = _cookieExpiryMs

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
        // No VK sign-in yet (or it expired): no window during a connect — the user signs in from
        // Settings → АнтиБС when the message asks for it.
        if (_cookieExpiryMs.value <= System.currentTimeMillis()) {
            fail(link, "VK login required", cfg("msg_auth_only",
                "Вход через OK больше не работает. Теперь нужна авторизация в VK: Настройки → АнтиБС."))
            return
        }
        val url = cfg("vk_url", "https://m.vk.ru/call/join/{hash}").replace("{hash}", link)
        val opened = MacTunnel.vkWebOpen(windowOptions("call", url).toString())
        if (!opened) {
            push(link, "error:VK window failed to open")
            return
        }
        when (val outcome = awaitOutcome()) {
            null, "closed" -> fail(link, "cancelled", null)
            "login_required" -> fail(link, "VK login required", cfg("msg_auth_only",
                "Вход через OK больше не работает. Теперь нужна авторизация в VK: Настройки → АнтиБС."))
            else -> if (outcome.startsWith("creds:")) sendCreds(link, outcome.removePrefix("creds:")) else fail(link, outcome, null)
        }
    }

    /** Settings → АнтиБС → «Войти в VK» / «Обновить VK-куки». */
    fun login() {
        if (!isAvailable) return
        scope.launch {
            val url = cfg("vk_login_url", "https://m.vk.ru/login")
            if (!MacTunnel.vkWebOpen(windowOptions("login", url).toString())) return@launch
            val outcome = awaitOutcome() ?: return@launch
            if (outcome.startsWith("login_done")) saveExpiry(outcome.substringAfter(':', "").toLongOrNull() ?: 0L)
        }
    }

    private suspend fun awaitOutcome(): String? {
        val limitMs = 10 * 60 * 1000L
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
        put("title", cfg(if (mode == "login") "title_login" else "title_call", if (mode == "login") "Вход в VK" else "АнтиБС: вход в звонок VK"))
        put("status_text", cfg("status_text", "Подключение к VK…"))
        put("joining_text", cfg("joining_text", "Присоединение к звонку…"))
        put("done_text", cfg("done_text", "Готово"))
        put("media_js", cfg("media_js", FAKE_MEDIA))
        put("intercept_js", cfg("intercept_js", INTERCEPTOR))
        put("join_js", cfg("join_js", AUTO_JOIN_SETUP))
        put("join_try_js", cfg("join_try_js", AUTO_JOIN_TRY))
        cfg("user_agent", "").takeIf { it.isNotBlank() }?.let { put("user_agent", it) }
        put("timeout_s", if (mode == "call") (cfg("vk_timeout_s", "60").toDoubleOrNull() ?: 60.0).coerceIn(10.0, 600.0) else 0.0)
        cfg("session_cookies", "").takeIf { it.isNotBlank() }?.let { m ->
            put("session_cookies", JsonArray(m.split(',').map { JsonPrimitive(it.trim()) }.filter { it.content.isNotEmpty() }))
        }
        cfg("login_markers", "").takeIf { it.isNotBlank() }?.let { m ->
            put("login_markers", JsonArray(m.split(',').map { JsonPrimitive(it.trim()) }.filter { it.content.isNotEmpty() }))
        }
    }

    private fun sendCreds(link: String, json: String) {
        val o = runCatching { Json.parseToJsonElement(json).jsonObject }.getOrNull()
        val user = o?.get("username")?.jsonPrimitive?.content.orEmpty()
        val pass = o?.get("credential")?.jsonPrimitive?.content.orEmpty()
        val urls = runCatching { o?.get("urls")?.jsonArray?.map { it.jsonPrimitive.content } }.getOrNull().orEmpty()
            .filter { it.startsWith("turn:") || it.startsWith("turns:") }
        if (user.isBlank() || pass.isBlank() || urls.isEmpty()) {
            fail(link, "no turn_server", null)
            return
        }
        val payload = buildJsonObject {
            put("u", user); put("p", pass); put("urls", JsonArray(urls.map { JsonPrimitive(it) }))
        }.toString()
        push(link, Base64.getEncoder().encodeToString(payload.toByteArray()))
        lastFailure = null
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

    // Offline defaults, the same as Android's VkCallAuthActivity (config.json antibs.* overrides them).
    private const val INTERCEPTOR = """
            (function() {
                if (window.__imba_vk_auth_installed) return;
                window.__imba_vk_auth_installed = true;
                function tryEmit(data) {
                    if (!data) return;
                    var ts = data.turn_server;
                    if (!ts && data.response && data.response.turn_server) ts = data.response.turn_server;
                    if (!ts && data.iceServers) {
                        for (var i = 0; i < data.iceServers.length; i++) {
                            var s = data.iceServers[i];
                            if (s.username && s.credential && s.urls) {
                                window.WdttVkAuth.onTurnServer(JSON.stringify(s));
                                return;
                            }
                        }
                    }
                    if (ts && ts.username && ts.credential && ts.urls) {
                        window.WdttVkAuth.onTurnServer(JSON.stringify(ts));
                    }
                }
                var origFetch = window.fetch;
                window.fetch = async function() {
                    var r = await origFetch.apply(this, arguments);
                    try {
                        var c = r.clone();
                        var t = await c.text();
                        if (t && t.indexOf('turn') !== -1) tryEmit(JSON.parse(t));
                    } catch(e) {}
                    return r;
                };
                var origOpen = XMLHttpRequest.prototype.open;
                var origSend = XMLHttpRequest.prototype.send;
                XMLHttpRequest.prototype.open = function(m, u) {
                    this._url = u;
                    return origOpen.apply(this, arguments);
                };
                XMLHttpRequest.prototype.send = function() {
                    var x = this;
                    x.addEventListener('load', function() {
                        try {
                            if (!x.responseText || x.responseText.indexOf('turn') === -1) return;
                            tryEmit(JSON.parse(x.responseText));
                        } catch(e) {}
                    });
                    return origSend.apply(this, arguments);
                };
            })();
        """

    private const val AUTO_JOIN_SETUP = """
            (function() {
                window.__imba_join_done = false;
                var reject = ['открыть в приложении','open in app','vk звонки','скачать приложение'];
                function norm(s) { return (s||'').replace(/\s+/g,' ').trim().toLowerCase(); }
                function score(el) {
                    var t = norm(el.innerText||el.textContent||el.value||'');
                    if (!t || t.length > 120) return -1;
                    for (var i=0;i<reject.length;i++) if (t.indexOf(reject[i])!==-1) return -1;
                    if (t==='продолжить в браузере'||t==='continue in browser') return 100;
                    if (t==='присоединиться'||t==='join') return 95;
                    if (t.indexOf('присоединиться')!==-1&&t.length<=40) return 55;
                    if (t==='join call'||t==='join the call'||t==='войти в звонок'||t==='присоединиться к звонку') return 90;
                    if (t.indexOf('as guest')!==-1||t.indexOf('как гость')!==-1) return 85;
                    if (t.indexOf('join')!==-1&&t.length<=24) return 50;
                    if (t==='продолжить'||t==='continue') return 40;
                    return -1;
                }
                window.__imba_tryJoin = function() {
                    if (window.__imba_join_done) return '';
                    var nodes = document.querySelectorAll('button,a,[role="button"],input[type="button"],input[type="submit"],[class*="Button"]');
                    var best=null, bs=-1;
                    for (var i=0;i<nodes.length;i++) {
                        var s=score(nodes[i]);
                        if (s>bs) { best=nodes[i]; bs=s; }
                    }
                    if (!best) return '';
                    try { best.scrollIntoView({block:'center'}); } catch(e){}
                    try { best.click(); } catch(e){}
                    window.__imba_join_done = true;
                    setTimeout(function(){ window.__imba_join_done = false; }, 2500);
                    return 'clicked:'+norm(best.innerText||'').substring(0,40);
                };
                return 'ready';
            })();
        """

    // Silent fake microphone and blank camera: the call page enables «Присоединиться» only with devices.
    private const val FAKE_MEDIA = """
        (function() {
            if (window.__imba_media) return; window.__imba_media = true;
            function fakeStream(c) {
                var tracks = [];
                try {
                    if (!c || c.audio) {
                        var ac = new (window.AudioContext || window.webkitAudioContext)();
                        var o = ac.createOscillator(), g = ac.createGain(); g.gain.value = 0;
                        var d = ac.createMediaStreamDestination(); o.connect(g); g.connect(d); o.start();
                        tracks = tracks.concat(d.stream.getAudioTracks());
                    }
                    if (c && c.video) {
                        var cv = document.createElement('canvas'); cv.width = 320; cv.height = 240;
                        cv.getContext('2d').fillRect(0, 0, 320, 240);
                        tracks = tracks.concat(cv.captureStream(1).getVideoTracks());
                    }
                } catch (e) {}
                return new MediaStream(tracks);
            }
            var md = navigator.mediaDevices || {};
            try { Object.defineProperty(navigator, 'mediaDevices', { value: md, configurable: true }); } catch (e) {}
            md.getUserMedia = function(c) { return Promise.resolve(fakeStream(c)); };
            md.enumerateDevices = function() { return Promise.resolve([
                { deviceId: 'imba-mic', kind: 'audioinput', label: 'Microphone', groupId: 'imba' },
                { deviceId: 'imba-cam', kind: 'videoinput', label: 'Camera', groupId: 'imba' },
                { deviceId: 'imba-out', kind: 'audiooutput', label: 'Speaker', groupId: 'imba' }]); };
            if (!md.addEventListener) { md.addEventListener = function() {}; md.removeEventListener = function() {}; }
            if (navigator.permissions && navigator.permissions.query) {
                var q = navigator.permissions.query.bind(navigator.permissions);
                navigator.permissions.query = function(d) {
                    if (d && (d.name === 'microphone' || d.name === 'camera')) return Promise.resolve({ state: 'granted', onchange: null });
                    return q(d);
                };
            }
        })();
    """

    private const val AUTO_JOIN_TRY =
        "(function(){ return (window.__imba_tryJoin && window.__imba_tryJoin()) || ''; })();"
}
