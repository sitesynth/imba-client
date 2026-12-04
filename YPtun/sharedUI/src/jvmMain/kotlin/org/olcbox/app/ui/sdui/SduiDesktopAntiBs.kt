package org.olcbox.app.ui.sdui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import kotlinx.coroutines.launch
import org.olcbox.app.vpn.desktop.DesktopVkAuth

/**
 * АнтиБС on the desktop: the VK sign-in date for the Settings card ({{vk_cookie_active}},
 * {{vk_cookie_expiry_date}}) and its JSON actions `vk_login`, which opens the VK window (macOS), `vk_logout`, and the same for OK ({{ok_cookie_active}}, `ok_login`, `ok_logout`).
 */
@Composable
fun ProvideDesktopAntiBs(content: @Composable () -> Unit) {
    val expiry by DesktopVkAuth.cookieExpiryMs.collectAsState()
    val okExpiry by DesktopVkAuth.okExpiryMs.collectAsState()
    LaunchedEffect(Unit) { DesktopVkAuth.check() }
    DesktopRadio.install()
    CompositionLocalProvider(
        LocalVkCookieExpiryMs provides expiry,
        LocalOkCookieExpiryMs provides okExpiry,
        LocalSduiActions provides { a ->
            when (a.name) {
                "vk_login" -> { DesktopVkAuth.login(); true }
                "vk_logout" -> { DesktopVkAuth.logout(); true }
                "ok_login" -> { DesktopVkAuth.okLogin(); true }
                "ok_logout" -> { DesktopVkAuth.okLogout(); true }
                "open_radio" -> { RadioBridge.open?.invoke(a.url ?: "https://tracksnack.live"); RadioBridge.open != null }
                else -> false
            }
        },
    ) { content() }
}

/** macOS: the radio window over the app; the track it reports is polled into [RadioBridge.now]. */
private object DesktopRadio {
    private var installed = false
    private var polling: kotlinx.coroutines.Job? = null

    fun install() {
        if (installed) return
        installed = true
        if (!org.olcbox.app.vpn.desktop.MacTunnel.radioAvailable) return
        RadioBridge.control = { org.olcbox.app.vpn.desktop.MacTunnel.radioControl(it) }
        RadioBridge.open = { url ->
            if (sduiUrlAllowed(url)) {
                val json = kotlinx.serialization.json.buildJsonObject {
                    put("url", kotlinx.serialization.json.JsonPrimitive(url))
                    put("back_text", kotlinx.serialization.json.JsonPrimitive(org.olcbox.app.remote.AppConfig.tr(
                        org.olcbox.app.ui.i18n.LocalizationState.effective == org.olcbox.app.ui.i18n.AppLanguage.Russian,
                        "← Назад к VPN", "← Back to VPN")))
                }
                org.olcbox.app.vpn.desktop.MacTunnel.radioOpen(json.toString())
                if (polling == null) polling = kotlinx.coroutines.GlobalScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    while (true) {
                        RadioBridge.now.value = org.olcbox.app.vpn.desktop.MacTunnel.radioState()?.let(::parse)
                        kotlinx.coroutines.delay(1500)
                    }
                }
            }
        }
    }

    private fun parse(s: String): RadioNow? = runCatching {
        val o = kotlinx.serialization.json.Json.parseToJsonElement(s) as kotlinx.serialization.json.JsonObject
        fun str(k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty()
        RadioNow(str("title"), str("artist"), str("playing") == "true")
    }.getOrNull()
}
