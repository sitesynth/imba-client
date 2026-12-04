package org.olcbox.app.ui.sdui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
    CompositionLocalProvider(
        LocalVkCookieExpiryMs provides expiry,
        LocalOkCookieExpiryMs provides okExpiry,
        LocalSduiActions provides { a ->
            when (a.name) {
                "vk_login" -> { DesktopVkAuth.login(); true }
                "vk_logout" -> { DesktopVkAuth.logout(); true }
                "ok_login" -> { DesktopVkAuth.okLogin(); true }
                "ok_logout" -> { DesktopVkAuth.okLogout(); true }
                else -> false
            }
        },
    ) { content() }
}
