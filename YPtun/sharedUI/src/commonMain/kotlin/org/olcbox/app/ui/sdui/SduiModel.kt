package org.olcbox.app.ui.sdui

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * A screen described as data (public/app/ui/<screen>.json). Only data: no code ever comes from the file.
 * Unknown fields are ignored, unknown node types are skipped, so newer JSON never breaks an older app.
 */
@Serializable
internal data class SduiScreen(
    /** Format version. An app that only knows older schemas ignores the file. */
    val schema: Int = 1,
    /** Revision of the content: the downloaded copy wins over the bundled one only if its rev is higher. */
    val rev: Int = 0,
    val screen: String = "",
    val top: List<SduiNode> = emptyList(),
    val body: List<SduiNode> = emptyList(),
    val bottom: List<SduiNode> = emptyList(),
    /** Start-up flow: an overlay screen shown first (after the splash) when the conditions hold, e.g. sign-in. */
    val gate: SduiGate? = null,
    /** Runs when the screen is shown (e.g. refresh_account to show the current balance). */
    @SerialName("on_open") val onOpen: SduiAction? = null,
    /** How the screen opens over the home screen: "sheet" = a panel sliding up from the bottom (like the settings), otherwise a full page. */
    val present: String? = null,
)

@Serializable
internal data class SduiGate(
    val screen: String = "",
    @SerialName("when") val cond: SduiWhen? = null,
    /** Screen to move to as soon as the user has signed in from [screen] (e.g. the cabinet). */
    @SerialName("after_login") val afterLogin: String? = null,
    /** Other sign-in screens of the flow (e.g. register) that also lead to [afterLogin]. */
    @SerialName("auth_screens") val authScreens: List<String> = emptyList(),
)

@Serializable
internal data class SduiNode(
    val type: String = "",
    val id: String? = null,
    /** Name of a ready-made look from the app config (theme.styles); fields set on the node win. */
    @SerialName("class") val cls: String? = null,
    val children: List<SduiNode> = emptyList(),
    @SerialName("when") val cond: SduiWhen? = null,
    /** Show only if true: "true"-like text after templates, or "A==B" / "A!=B" (e.g. {{form.server}}=={{item.id}}). */
    @SerialName("show_if") val showIf: String? = null,
    // content
    val text: String? = null,
    val subtitle: String? = null,
    val i18n: Map<String, String>? = null,
    val icon: String? = null,
    val url: String? = null,
    val widget: String? = null,
    val action: SduiAction? = null,
    // text / button look
    val style: String? = null,          // title | body | small | label
    val variant: String? = null,        // button: filled | tonal | outlined | text
    val bold: Boolean? = null,
    val size: Float? = null,            // font sp / icon dp / divider thickness
    val color: String? = null,          // #RRGGBB, #AARRGGBB or a theme token
    // box model
    val bg: String? = null,
    val radius: Float? = null,
    val padding: Float? = null,
    @SerialName("padding_h") val paddingH: Float? = null,
    @SerialName("padding_v") val paddingV: Float? = null,
    @SerialName("padding_start") val paddingStart: Float? = null,
    @SerialName("padding_end") val paddingEnd: Float? = null,
    @SerialName("padding_top") val paddingTop: Float? = null,
    @SerialName("padding_bottom") val paddingBottom: Float? = null,
    val width: Float? = null,
    val height: Float? = null,
    @SerialName("max_width") val maxWidth: Float? = null,
    val fill: String? = null,           // width | height | both
    val weight: Float? = null,
    // layout
    val spacing: Float? = null,
    val align: String? = null,          // start | center | end (cross axis); for box: top_start ... center
    val arrange: String? = null,        // start | center | end | between | around (main axis)
    val columns: Int? = null,           // grid
    /** Hard offset shadow of the site (dp) and its color; border width in dp (ink); big letters. */
    val shadow: Float? = null,
    @SerialName("shadow_color") val shadowColor: String? = null,
    val border: Float? = null,
    val caps: Boolean? = null,
    /** icon: SVG path data drawn in black (tinted by color) instead of a named icon; viewBox = icon_viewport (default 24). */
    @SerialName("icon_path") val iconPath: String? = null,
    @SerialName("icon_viewport") val iconViewport: Float? = null,
    /** icon: turns while this template is "1" (e.g. {{radio_playing}}). */
    val spin: String? = null,
    /** text: one line that runs when it does not fit. */
    val marquee: Boolean? = null,
    /** progress: filled share = value / max (templates allowed, e.g. {{item.used_gb}} / {{item.data_gb}}). */
    val value: String? = null,
    val max: String? = null,
    /** Widget options, e.g. server_list: {"hide_add": "logged_in" | "always"}. */
    val options: Map<String, String>? = null,
)

@Serializable
internal data class SduiAction(
    val name: String = "",
    val url: String? = null,
    val screen: String? = null,
    val text: String? = null,
    // ---- `api`: a request to api.imba.live described entirely in JSON (forms without an app update) ----
    /** GET | POST (default POST). `url` is the path and must start with /v1/. */
    val method: String? = null,
    /** JSON body; values may use {{form.<input id>}} and {{data keys}}. */
    val body: Map<String, String>? = null,
    /** Take `token` from the answer and sign in with it. */
    val login: Boolean? = null,
    @SerialName("success_text") val successText: String? = null,
    @SerialName("error_text") val errorText: String? = null,
    /** Next action after success (e.g. register -> login -> open the cabinet). */
    val then: SduiAction? = null,
    /** `set` action: put [value] (templates allowed) into the form field [key]. */
    val key: String? = null,
    val value: String? = null,
    /** Field of the answer holding an https link to open (e.g. "payment_url" of an invoice). */
    val open: String? = null,
)

/** Show the node only when every present condition holds. */
@Serializable
internal data class SduiWhen(
    val platform: List<String>? = null,   // android | desktop | ios | mobile
    val os: List<String>? = null,         // macos | windows | linux | android | ios
    val theme: String? = null,            // dark | light
    @SerialName("logged_in") val loggedIn: Boolean? = null,
    @SerialName("has_subscription") val hasSubscription: Boolean? = null,
    val connected: Boolean? = null,
    val lang: List<String>? = null,
    @SerialName("min_width") val minWidth: Int? = null,
    @SerialName("max_width") val maxWidth: Int? = null,
    val layout: String? = null,           // wide | narrow
)

internal object SduiSchema {
    /** Engine version. A screen file with a larger "schema" is ignored by this app; the site can publish `<screen>.e<N>.json` for engine N. */
    const val SUPPORTED = 4   // 4: the radio widget (files with it are skipped by older apps)
    const val MAX_CHARS = 256_000
    private const val MAX_NODES = 500
    private const val MAX_DEPTH = 24

    val containers = setOf("column", "row", "box", "card", "scroll", "grid", "list", "menu")
    val leaves = setOf("text", "button", "icon", "image", "divider", "spacer", "banner", "widget", "input", "icon_button", "progress", "qr", "marquee", "lottie")
    /** Widgets that emit several rows into a scrolling list; each may appear once per scroll list. */
    val lazyWidgets = setOf("server_list", "subscriptions_refresh", "selection_bar")
    /** A screen without these is rejected, so a bad file cannot leave the user unable to connect. */
    val required = mapOf("home" to listOf("connect_button", "server_list"))

    val actions = setOf(
        "connect_toggle", "auto_connect", "open_add_sheet", "open_settings", "open_logs", "open_url",
        "open_screen", "back", "paste_clipboard", "refresh_subscriptions", "copy_config", "exit",
        "open_cabinet", "login", "login_code", "logout", "api", "refresh_account", "set", "switch_screen", "home", "copy", "set_language", "set_theme", "ping_servers", "open_session", "vk_login", "vk_logout", "ok_login", "ok_logout", "open_radio",
    )

    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    /** Parses and validates [text]; null means "do not use this file". */
    fun parse(text: String, expectedScreen: String): SduiScreen? {
        if (text.length > MAX_CHARS) return null
        val s = runCatching { json.decodeFromString<SduiScreen>(text) }.getOrNull() ?: return null
        if (s.schema > SUPPORTED || s.schema < 1) return null
        if (s.screen != expectedScreen) return null
        var count = 0
        var bad = false
        val widgets = mutableListOf<String>()
        fun walk(n: SduiNode, depth: Int, inScroll: Boolean) {
            count++
            if (count > MAX_NODES || depth > MAX_DEPTH) { bad = true; return }
            if (n.type == "scroll" && inScroll) bad = true         // a scroll in a scroll has no height to measure
            if (n.type == "widget") {
                val w = n.widget ?: ""
                widgets += w
            }
            if (n.type == "scroll") {
                // row keys must be unique inside one list; the same widget in another list (e.g. the wide layout) is fine
                val lazyHere = n.children.filter { it.type == "widget" && it.widget in lazyWidgets }.map { it.widget }
                if (lazyHere.size != lazyHere.toSet().size) bad = true
            }
            n.children.forEach { walk(it, depth + 1, inScroll || n.type == "scroll") }
        }
        (s.top + s.body + s.bottom).forEach { walk(it, 0, false) }
        if (bad) return null
        if (required[expectedScreen]?.any { it !in widgets } == true) return null
        return s
    }
}
