package org.olcbox.app.ui.auth

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.http.parseQueryString
import io.ktor.util.encodeBase64
import io.ktor.util.generateNonce
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.olcbox.app.data.datasource.createProxyHttpClient
import org.olcbox.app.ui.sdui.sduiUrlAllowed
import org.olcbox.app.ui.splash.SplashDisk

/**
 * Sign-in of the IMBA account in the desktop app (and anywhere the system browser can be opened):
 *  1. [loginUrl] opens the site's sign-in in the SYSTEM browser (Google/VK refuse embedded browsers), with a PKCE challenge;
 *  2. the site returns to the app with imba://login?code=..&state=.. -> [handleLoginLink] exchanges the code
 *     (with the verifier) for the account token;
 *  3. users who only use the bot get an 8-digit code from /app there, entered in the app -> [loginWithCode].
 * The token then reads the profile and the account's subscription links, which are imported into the app.
 */
object ImbaAuth {
    private val API get() = org.olcbox.app.remote.AppConfig.link("api", "https://api.imba.live")
    val DEFAULT_SITE get() = org.olcbox.app.remote.AppConfig.link("site", "https://www.imba.live")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val _token = MutableStateFlow(readKept("keep_token"))
    val token: StateFlow<String?> = _token

    private val _profile = MutableStateFlow<Map<String, String>>(emptyMap())
    /** Flat scalar fields of /v1/me as me_<field> (me_email, me_balance, me_plan_name ...) for {{templates}} in JSON. */
    val profile: StateFlow<Map<String, String>> = _profile

    private val _version = MutableStateFlow(0)
    /** Bumped after every account refresh: lists in JSON screens reload when it changes. */
    val version: StateFlow<Int> = _version

    /** Subscription links of the account that the UI should import. */
    val imports = MutableSharedFlow<String>(extraBufferCapacity = 16)
    /** Short messages for the user (snackbar). */
    val notices = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** Subscription links of the signed-in account (from /v1/me/vpn): the app keeps ONLY these subscriptions. */
    private val _accountSubs = MutableStateFlow<Set<String>>(emptySet())
    val accountSubs: StateFlow<Set<String>> = _accountSubs

    private var pending: Pair<String, String>? = null   // verifier to state of the login in progress

    private fun readKept(name: String): String? =
        SplashDisk.read(name)?.decodeToString()?.trim()?.takeIf { it.isNotEmpty() }

    private fun keep(name: String, value: String) = SplashDisk.write(name, value.encodeToByteArray())

    private fun b64url(bytes: ByteArray) = bytes.encodeBase64().replace('+', '-').replace('/', '_').trimEnd('=')

    /** Loads the profile of an already signed-in account at app start. */
    fun start() {
        if (_token.value != null) scope.launch { refresh() }
    }

    /** Address for the system browser. [site] comes from JSON (only the project's own domains are accepted). */
    fun loginUrl(site: String?): String {
        val verifier = generateNonce() + generateNonce()          // 64 hex chars from a secure random source
        val state = generateNonce().take(16)
        pending = verifier to state
        val challenge = b64url(Sha256.digest(verifier.encodeToByteArray()))
        val base = site?.takeIf { sduiUrlAllowed(it) }?.trimEnd('/') ?: DEFAULT_SITE
        return "$base/api/auth/desktop?challenge=$challenge&state=$state"
    }

    /** yptun://login?code=..&state=.. — false if this is not a login link. */
    fun handleLoginLink(link: String): Boolean {
        // imba://login is ours; yptun://login is accepted for links issued by older site/app versions
        if (!link.startsWith("imba://login") && !link.startsWith("yptun://login")) return false
        val query = link.substringAfter('?', "")
        val params = parseQueryString(query)
        val code = params["code"]
        val state = params["state"].orEmpty()
        val p = pending
        scope.launch {
            if (code.isNullOrBlank() || p == null || p.second != state) {
                notices.emit("Вход не удался: ссылка устарела. Начните вход заново из приложения.")
            } else {
                pending = null
                finish(exchange(code, p.first))
            }
        }
        return true
    }

    /** The 8-digit code from the bot's /app command. */
    fun loginWithCode(code: String) {
        val clean = code.filter { it.isDigit() }
        scope.launch {
            if (clean.length != 8) notices.emit("Код состоит из 8 цифр.") else finish(exchange(clean, null))
        }
    }

    fun logout() {
        _token.value = null
        _profile.value = emptyMap()
        _accountSubs.value = emptySet()
        keep("keep_token", "")
        keep("keep_imported", "")      // the next account imports its own subscription again
    }

    private suspend fun finish(token: String?) {
        if (token == null) {
            notices.emit("Вход не удался. Проверьте код и попробуйте ещё раз.")
            return
        }
        _token.value = token
        keep("keep_token", token)
        notices.emit("Вы вошли в аккаунт IMBA")
        refresh()
    }

    private suspend fun exchange(code: String, verifier: String?): String? = runCatching {
        val client = createProxyHttpClient(requestTimeoutMs = 15_000, socketTimeoutMs = 15_000)
        try {
            val body = buildJsonObject {
                put("code", code)
                if (verifier != null) put("verifier", verifier)
            }.toString()
            val r = client.post("$API/v1/auth/app/exchange") {
                contentType(ContentType.Application.Json)
                setBody(body)
            }
            if (!r.status.isSuccess()) return@runCatching null
            val o = json.parseToJsonElement(r.bodyAsText()).jsonObject
            listOf("token", "access_token", "jwt").firstNotNullOfOrNull { (o[it] as? JsonPrimitive)?.contentOrNull }
                ?.takeIf { it.isNotBlank() }
        } finally {
            runCatching { client.close() }
        }
    }.getOrNull()

    /** The balance in the currency chosen in the account (the API keeps it in USD and sends the rates), like the site shows it. */
    private fun balanceText(o: JsonObject): String {
        fun num(e: kotlinx.serialization.json.JsonElement?) = (e as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()
        fun money(x: Double): String { val c = kotlin.math.round(x * 100).toLong(); return "${c / 100}.${(c % 100).toString().padStart(2, '0')}" }
        val usd = num(o["balance"]) ?: 0.0
        val rates = o["rates"] as? JsonObject
        return when ((o["currency"] as? JsonPrimitive)?.contentOrNull?.uppercase()) {
            "RUB" -> "${kotlin.math.round(usd * (num(rates?.get("RUB")) ?: 90.0)).toLong()} ₽"
            "EUR" -> "€" + money(usd * (num(rates?.get("EUR")) ?: 0.92))
            else -> "$" + money(usd)
        }
    }

    /** Profile for the templates plus the subscription links not imported yet. */
    suspend fun refresh() {
        val token = _token.value ?: return
        runCatching {
            val client = createProxyHttpClient(requestTimeoutMs = 15_000, socketTimeoutMs = 15_000)
            try {
                val me = client.get("$API/v1/me") { header(HttpHeaders.Authorization, "Bearer $token") }
                if (me.status.value == 401) { logout(); return@runCatching }
                if (me.status.isSuccess()) {
                    val o = json.parseToJsonElement(me.bodyAsText()).jsonObject
                    _profile.value = o.entries.mapNotNull { (k, v) ->
                        (v as? JsonPrimitive)?.contentOrNull?.let { "me_$k" to it }
                    }.toMap() + ("me_balance_text" to balanceText(o))
                }
                // how many eSIMs / cards the account has: the top icons of those sections are grey while it is zero
                suspend fun count(path: String): String? {
                    val r = client.get("$API$path") { header(HttpHeaders.Authorization, "Bearer $token") }
                    return if (r.status.isSuccess()) ((json.parseToJsonElement(r.bodyAsText()) as? JsonArray)?.size ?: 0).toString() else null
                }
                runCatching {
                    val extra = listOfNotNull(count("/v1/me/esims")?.let { "me_esims_count" to it }, count("/v1/me/cards")?.let { "me_cards_count" to it }).toMap()
                    _profile.value = _profile.value + extra
                }
                val vpn = client.get("$API/v1/me/vpn") { header(HttpHeaders.Authorization, "Bearer $token") }
                if (vpn.status.isSuccess()) {
                    val arr = json.parseToJsonElement(vpn.bodyAsText()) as? JsonArray ?: return@runCatching
                    val done = readKept("keep_imported")?.lines()?.toSet().orEmpty()
                    _accountSubs.value = arr.mapNotNull { ((it as? JsonObject)?.get("server_key") as? JsonPrimitive)?.contentOrNull }
                        .filter { it.startsWith("http") }.map { it.trim().trimEnd('/').lowercase() }.toSet()
                    val fresh = arr.mapNotNull { ((it as? JsonObject)?.get("server_key") as? JsonPrimitive)?.contentOrNull }
                        .filter { it.startsWith("http") && it !in done }.distinct()
                    if (fresh.isNotEmpty()) {
                        keep("keep_imported", (done + fresh).joinToString("\n"))
                        fresh.forEach { imports.emit(it) }
                    }
                    // the WDTT channels of the same subscription (personal passwords): used by «Обход блокировок»
                    val short = arr.firstNotNullOfOrNull { ((it as? JsonObject)?.get("server_key") as? JsonPrimitive)?.contentOrNull }
                        ?.takeIf { it.startsWith("http") }?.trimEnd('/')?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                    if (short != null) {
                        val w = client.get("$API/v1/sub/wdtt/$short.txt")
                        if (w.status.isSuccess()) {
                            val seen = readKept("keep_imported")?.lines()?.toSet().orEmpty()
                            val links = w.bodyAsText().lines().map { it.trim() }.filter { it.startsWith("qwdtt://") && it !in seen }
                            if (links.isNotEmpty()) {
                                keep("keep_imported", (seen + links).joinToString("\n"))
                                links.forEach { imports.emit(it) }
                            }
                        }
                    }
                }
            } finally {
                runCatching { client.close() }
            }
        }
        _version.value = _version.value + 1
    }

    // ---- Support chat (same API as the site's support widget: /v1/support/tickets) ----

    internal data class SupportMessage(val role: String, val event: String?, val text: String, val at: String)
    internal data class SupportThread(val ticketId: String?, val status: String, val messages: List<SupportMessage>)

    private fun parseThread(text: String): SupportThread? {
        val o = json.parseToJsonElement(text) as? JsonObject ?: return null
        fun str(e: kotlinx.serialization.json.JsonElement?) = (e as? JsonPrimitive)?.contentOrNull
        val transcript = (o["transcript"] as? JsonArray).orEmpty().mapNotNull { m ->
            val mo = m as? JsonObject ?: return@mapNotNull null
            SupportMessage(str(mo["role"]) ?: "system", str(mo["event"]), str(mo["text"]).orEmpty(), str(mo["at"]).orEmpty())
        }
        return SupportThread(str(o["ticket_id"]), str(o["status"]) ?: "open", transcript)
    }

    /** The active ticket with its messages; an empty thread when the user never wrote; null when the request failed. */
    internal suspend fun supportLoad(): SupportThread? {
        val token = _token.value ?: return null
        return runCatching {
            val client = createProxyHttpClient(requestTimeoutMs = 15_000, socketTimeoutMs = 15_000)
            try {
                val list = client.get("$API/v1/support/tickets") { header(HttpHeaders.Authorization, "Bearer $token") }
                if (list.status.value == 401) { logout(); return@runCatching null }
                if (!list.status.isSuccess()) return@runCatching null
                val tickets = (json.parseToJsonElement(list.bodyAsText()) as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
                val active = tickets.firstOrNull { (it["status"] as? JsonPrimitive)?.contentOrNull != "closed" } ?: tickets.firstOrNull()
                val id = (active?.get("ticket_id") as? JsonPrimitive)?.contentOrNull
                    ?: return@runCatching SupportThread(null, "open", emptyList())
                val detail = client.get("$API/v1/support/tickets/$id") { header(HttpHeaders.Authorization, "Bearer $token") }
                if (detail.status.isSuccess()) parseThread(detail.bodyAsText()) else null
            } finally {
                runCatching { client.close() }
            }
        }.getOrNull()
    }

    /** Sends a message to the open ticket, or opens a new one; returns the updated thread. */
    internal suspend fun supportSend(ticketId: String?, message: String): SupportThread? {
        val token = _token.value ?: return null
        return runCatching {
            val client = createProxyHttpClient(requestTimeoutMs = 15_000, socketTimeoutMs = 15_000)
            try {
                val url = if (ticketId != null) "$API/v1/support/tickets/$ticketId/messages" else "$API/v1/support/tickets"
                val r = client.post(url) {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    contentType(ContentType.Application.Json)
                    setBody(buildJsonObject { put("message", message) }.toString())
                }
                if (r.status.isSuccess()) parseThread(r.bodyAsText()) else null
            } finally {
                runCatching { client.close() }
            }
        }.getOrNull()
    }

    // ---- Generic request from JSON screens (`api` action): login, register, password reset, promo... ----

    private fun humanError(code: Int, detail: String?): String {
        val ru = org.olcbox.app.ui.i18n.LocalizationState.effective == org.olcbox.app.ui.i18n.AppLanguage.Russian
        val known = mapOf(
            "Invalid email or password" to ("Неверная почта или пароль" to "Wrong email or password"),
            "Email already registered" to ("Эта почта уже зарегистрирована — войдите" to "This email is already registered, sign in"),
            "Password must be at least 6 characters" to ("Пароль — минимум 6 символов" to "Password must be at least 6 characters"),
            "Account disabled" to ("Аккаунт отключён" to "Account disabled"),
        )
        known[detail]?.let { return if (ru) it.first else it.second }
        return when {
            code == 402 -> org.olcbox.app.remote.AppConfig.tr(ru, "Недостаточно средств на балансе — пополните его.", "Not enough balance, top it up.")
            code == 429 -> org.olcbox.app.remote.AppConfig.tr(ru, "Слишком много попыток. Подождите пару минут.", "Too many attempts. Wait a couple of minutes.")
            code == 422 -> org.olcbox.app.remote.AppConfig.tr(ru, "Проверьте, правильно ли заполнены поля.", "Check the fields.")
            detail != null -> detail
            code == 0 -> org.olcbox.app.remote.AppConfig.tr(ru, "Нет связи с сервером. Проверьте интернет.", "No connection to the server.")
            else -> org.olcbox.app.remote.AppConfig.tr(ru, "Не получилось, попробуйте ещё раз.", "Something went wrong, try again.")
        }
    }

    /** Only paths of our API; the answer's `token` signs in when [login]. Returns true on success. */
    internal suspend fun callApi(
        path: String,
        method: String,
        rawBody: Map<String, String>,
        login: Boolean,
        successText: String?,
        errorText: String?,
    ): JsonObject? {
        if (!path.startsWith("/v1/") || ".." in path || "://" in path || ' ' in path) return null
        // the site trims the email too: a space from paste or autofill must not turn a right password into «wrong password»
        val body = rawBody.mapValues { (k, v) ->
            when (k) {
                "email" -> v.trim()
                // the e-mail holds a link ...?token=XXXX: the whole link or just the code may be pasted
                "token" -> v.trim().let { t -> if ("token=" in t) t.substringAfter("token=").substringBefore('&').substringBefore('#') else t }
                else -> v
            }
        }
        var code = 0
        var answer: JsonObject? = null
        runCatching {
            val client = createProxyHttpClient(requestTimeoutMs = 20_000, socketTimeoutMs = 20_000)
            try {
                val token = _token.value
                val r = if (method.equals("GET", ignoreCase = true)) {
                    client.get("$API$path") { if (token != null) header(HttpHeaders.Authorization, "Bearer $token") }
                } else if (method.equals("PATCH", ignoreCase = true)) {
                    client.patch("$API$path") {
                        if (token != null) header(HttpHeaders.Authorization, "Bearer $token")
                        contentType(ContentType.Application.Json)
                        setBody(buildJsonObject { body.forEach { (k, v) -> put(k, v) } }.toString())
                    }
                } else {
                    client.post("$API$path") {
                        if (token != null) header(HttpHeaders.Authorization, "Bearer $token")
                        contentType(ContentType.Application.Json)
                        setBody(buildJsonObject { body.forEach { (k, v) -> put(k, v) } }.toString())
                    }
                }
                code = r.status.value
                answer = runCatching { json.parseToJsonElement(r.bodyAsText()) as? JsonObject }.getOrNull()
            } finally {
                runCatching { client.close() }
            }
        }
        val ok = code in 200..299
        if (!ok) {
            val detail = (answer?.get("detail") as? JsonPrimitive)?.contentOrNull
            notices.emit(errorText ?: humanError(code, detail))
            return null
        }
        if (login) {
            val t = (answer?.get("token") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            if (t != null) {
                _token.value = t
                keep("keep_token", t)
                scope.launch { refresh() }
            }
        }
        successText?.let { notices.emit(it) }
        return answer ?: JsonObject(emptyMap())
    }

    fun refreshAccount() {
        scope.launch { refresh() }
    }

    private fun cleanNum(t: String) = if (t.endsWith(".0")) t.dropLast(2) else t

    private fun flatRow(o: JsonObject, extra: Map<String, String> = emptyMap()): Map<String, String> {
        val m = LinkedHashMap<String, String>(extra)
        for ((k, v) in o) {
            when (v) {
                is JsonPrimitive -> v.contentOrNull?.let { m[k] = cleanNum(it) }
                is JsonObject -> for ((k2, v2) in v) (v2 as? JsonPrimitive)?.contentOrNull?.let { m["$k.$k2"] = cleanNum(it) }
                else -> {}
            }
        }
        return m
    }

    /**
     * GET for JSON lists. `path#a.b` takes the part a.b of the answer. Rows: an array of objects; an object of objects
     * (the eSIM catalog by country: row = the value + `key`); an object of plain values (prices by size: `key`, `value`);
     * any other object is one row. Scalar fields become text ("790.0" -> "790"), nested objects as "outer.inner".
     */
    internal suspend fun getList(pathWithPointer: String): List<Map<String, String>>? {
        val path = pathWithPointer.substringBefore('#')
        val pointer = pathWithPointer.substringAfter('#', "").split('.').filter { it.isNotBlank() }
        if (!path.startsWith("/v1/") || ".." in path || "://" in path || ' ' in path) return null
        return runCatching {
            val client = createProxyHttpClient(requestTimeoutMs = 15_000, socketTimeoutMs = 15_000)
            try {
                val token = _token.value
                val r = client.get("$API$path") { if (token != null) header(HttpHeaders.Authorization, "Bearer $token") }
                if (!r.status.isSuccess()) return@runCatching null
                var e: kotlinx.serialization.json.JsonElement? = json.parseToJsonElement(r.bodyAsText())
                for (seg in pointer) e = (e as? JsonObject)?.get(seg)
                when (val v = e) {
                    is JsonArray -> v.mapNotNull { it as? JsonObject }.map { flatRow(it) }
                    is JsonObject -> when {
                        v.isNotEmpty() && v.values.all { it is JsonObject } ->
                            v.entries.map { (k, x) -> flatRow(x as JsonObject, mapOf("key" to k)) }
                        v.isNotEmpty() && v.values.all { it is JsonPrimitive } ->
                            v.entries.map { (k, x) -> mapOf("key" to k, "value" to cleanNum((x as JsonPrimitive).content)) }
                        else -> listOf(flatRow(v))
                    }
                    else -> null
                }
            } finally {
                runCatching { client.close() }
            }
        }.getOrNull()
    }
}
