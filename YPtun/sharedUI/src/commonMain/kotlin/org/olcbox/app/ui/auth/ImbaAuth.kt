package org.olcbox.app.ui.auth

import io.ktor.client.request.get
import io.ktor.client.request.header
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
 *  2. the site returns to the app with yptun://login?code=..&state=.. -> [handleLoginLink] exchanges the code
 *     (with the verifier) for the account token;
 *  3. users who only use the bot get an 8-digit code from /app there, entered in the app -> [loginWithCode].
 * The token then reads the profile and the account's subscription links, which are imported into the app.
 */
object ImbaAuth {
    private const val API = "https://api.imba.live"
    const val DEFAULT_SITE = "https://www.imba.live"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val _token = MutableStateFlow(readKept("keep_token"))
    val token: StateFlow<String?> = _token

    private val _profile = MutableStateFlow<Map<String, String>>(emptyMap())
    /** Flat scalar fields of /v1/me as me_<field> (me_email, me_balance, me_plan_name ...) for {{templates}} in JSON. */
    val profile: StateFlow<Map<String, String>> = _profile

    /** Subscription links of the account that the UI should import. */
    val imports = MutableSharedFlow<String>(extraBufferCapacity = 16)
    /** Short messages for the user (snackbar). */
    val notices = MutableSharedFlow<String>(extraBufferCapacity = 8)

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
        if (!link.startsWith("yptun://login")) return false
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
        keep("keep_token", "")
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
                    }.toMap()
                }
                val vpn = client.get("$API/v1/me/vpn") { header(HttpHeaders.Authorization, "Bearer $token") }
                if (vpn.status.isSuccess()) {
                    val arr = json.parseToJsonElement(vpn.bodyAsText()) as? JsonArray ?: return@runCatching
                    val done = readKept("keep_imported")?.lines()?.toSet().orEmpty()
                    val fresh = arr.mapNotNull { ((it as? JsonObject)?.get("server_key") as? JsonPrimitive)?.contentOrNull }
                        .filter { it.startsWith("http") && it !in done }.distinct()
                    if (fresh.isNotEmpty()) {
                        keep("keep_imported", (done + fresh).joinToString("\n"))
                        fresh.forEach { imports.emit(it) }
                    }
                }
            } finally {
                runCatching { client.close() }
            }
        }
    }
}
