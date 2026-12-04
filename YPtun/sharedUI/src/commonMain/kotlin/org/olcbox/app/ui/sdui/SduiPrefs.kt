package org.olcbox.app.ui.sdui

import androidx.compose.runtime.staticCompositionLocalOf
import org.olcbox.app.ui.i18n.AppLanguage

/**
 * App preferences that JSON screens may change (actions "set_language" / "set_theme"). Each platform shell
 * provides the functions that persist them (desktop settings, Android preferences); the default does nothing.
 */
class SduiPrefs(
    val setLanguage: (AppLanguage) -> Unit = {},
    val setLightTheme: (Boolean) -> Unit = {},
)

val LocalSduiPrefs = staticCompositionLocalOf { SduiPrefs() }

/** VK cookie expiry timestamp (ms since epoch) provided by the Android host; 0 = unknown / not set. */
val LocalVkCookieExpiryMs = staticCompositionLocalOf { 0L }

/** OK sign-in expiry (ms since epoch) for the АнтиБС card, provided by the desktop host; 0 = not signed in. */
val LocalOkCookieExpiryMs = staticCompositionLocalOf { 0L }
