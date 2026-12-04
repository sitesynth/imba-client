package org.olcbox.app.ui.sdui

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.ktor.client.request.get
import kotlinx.coroutines.launch
import io.ktor.client.statement.bodyAsBytes
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.olcbox.app.data.datasource.createProxyHttpClient
import org.olcbox.app.ui.theme.imbaHardShadow
import org.olcbox.app.ui.theme.imbaPanel

/** Facts the `when` conditions are checked against. */
internal class SduiEnv(
    val platform: String,
    val os: String,
    val dark: Boolean,
    val loggedIn: Boolean,
    val hasSubscription: Boolean,
    val connected: Boolean,
    val lang: String,
    val widthDp: Int,
    val wide: Boolean,
)

internal fun SduiWhen?.matches(env: SduiEnv): Boolean {
    if (this == null) return true
    if (platform != null && env.platform !in platform) return false
    if (os != null && env.os !in os) return false
    if (theme != null && (theme == "dark") != env.dark) return false
    if (loggedIn != null && loggedIn != env.loggedIn) return false
    if (hasSubscription != null && hasSubscription != env.hasSubscription) return false
    if (connected != null && connected != env.connected) return false
    if (lang != null && env.lang !in lang) return false
    if (minWidth != null && env.widthDp < minWidth) return false
    if (maxWidth != null && env.widthDp > maxWidth) return false
    if (layout != null && (layout == "wide") != env.wide) return false
    return true
}

/** A native widget: its logic lives in the app, JSON only decides where it goes. */
internal class SduiWidget(val visible: () -> Boolean = { true }, val content: @Composable (SduiNode) -> Unit)

internal class SduiHost(
    val env: SduiEnv,
    val widgets: Map<String, SduiWidget>,
    /** Widgets that add several rows straight into a scrolling list (they are only valid inside `scroll`). */
    val lazyWidgets: Map<String, LazyListScope.(SduiNode) -> Unit>,
    /** Values for {{name}} in texts. */
    val data: Map<String, String>,
    val scrollState: LazyListState?,
    val uriHandler: UriHandler,
    /** Values typed into `input` nodes, by their id. */
    val form: androidx.compose.runtime.snapshots.SnapshotStateMap<String, String>,
    val scope: kotlinx.coroutines.CoroutineScope,
    /** Runs a whitelisted action; the host decides how (unknown names are never passed in). */
    val onAction: (SduiAction) -> Unit,
    /** Rows the app itself provides for `list` nodes with url "local:<name>" (e.g. "subscriptions"): no network, live. */
    val sources: Map<String, () -> List<Map<String, String>>> = emptyMap(),
) {
    /** The same host with extra template values (list items: item.<field>). */
    fun withData(extra: Map<String, String>) =
        SduiHost(env, widgets, lazyWidgets, data + extra, scrollState, uriHandler, form, scope, onAction, sources)

    /** {{form.x}} from the inputs, then {{key}} from [data]. */
    fun fill(s: String): String {
        var out = s
        form.forEach { (k, v) -> out = out.replace("{{form.$k}}", v) }
        data.forEach { (k, v) -> out = out.replace("{{$k}}", v) }
        return out.replace(Regex("\\{\\{[A-Za-z0-9_.]+\\}\\}"), "")
    }

    fun dispatch(a: SduiAction?) {
        if (a == null || a.name !in SduiSchema.actions) return
        if (a.name == "api") {
            val path = a.url ?: return
            scope.launch {
                val ok = org.olcbox.app.ui.auth.ImbaAuth.callApi(
                    path = path,
                    method = a.method ?: "POST",
                    rawBody = a.body.orEmpty().mapValues { fill(it.value) },
                    login = a.login == true,
                    successText = a.successText,
                    errorText = a.errorText,
                )
                if (ok != null) {
                    a.open?.let { field ->
                        (ok[field] as? kotlinx.serialization.json.JsonPrimitive)?.content
                            ?.takeIf { it.startsWith("https://") }
                            ?.let { runCatching { uriHandler.openUri(it) } }
                    }
                    dispatch(a.then)
                }
            }
            return
        }
        if (a.name == "copy") {
            onAction(a.copy(text = fill(a.text.orEmpty())))
            return
        }
        if (a.name == "set") {
            val k = a.key ?: return
            form[k] = fill(a.value.orEmpty())
            dispatch(a.then)
            return
        }
        if (a.name == "refresh_account") {
            org.olcbox.app.ui.auth.ImbaAuth.refreshAccount()
            return
        }
        if (a.name == "open_url") {
            val u = a.url ?: return
            if (sduiUrlAllowed(u)) runCatching { uriHandler.openUri(u) }
            dispatch(a.then)
            return
        }
        onAction(a)
    }

    fun text(n: SduiNode): String {
        val base = n.i18n?.let { it[env.lang] ?: it["en"] ?: it["ru"] ?: it.values.firstOrNull() } ?: n.text ?: ""
        return data.entries.fold(base) { acc, e -> acc.replace("{{" + e.key + "}}", e.value) }
            .replace(Regex("\\{\\{[A-Za-z0-9_.]+\\}\\}"), "")
    }
}

/** Conditions of the node: `when` (environment) and `show_if` (data of the screen / list row). */
internal fun SduiNode.visible(host: SduiHost): Boolean {
    if (!cond.matches(host.env)) return false
    val expr = showIf ?: return true
    val t = host.fill(expr).trim()
    return when {
        "==" in t -> t.substringBefore("==").trim() == t.substringAfter("==").trim()
        "!=" in t -> t.substringBefore("!=").trim() != t.substringAfter("!=").trim()
        else -> t.equals("true", ignoreCase = true) || t == "1"
    }
}

private val allowedHosts = listOf("imba.run", "imba.live", "usdc.lu", "t.me", "vk.com", "vk.ru")

/** Links from JSON open only over https to the project's own domains and its social pages. */
internal fun sduiUrlAllowed(url: String): Boolean {
    if (!url.startsWith("https://")) return false
    val rest = url.removePrefix("https://")
    val host = rest.takeWhile { it != '/' && it != '?' && it != '#' }.lowercase()
    if (host.isEmpty() || '@' in host || ':' in host) return false
    return allowedHosts.any { host == it || host.endsWith(".$it") }
}

private val known = SduiSchema.containers + SduiSchema.leaves

/** Renders the nodes whose conditions hold, one after another (the slot of a Scaffold, a Column body). */
@Composable
internal fun SduiNodes(nodes: List<SduiNode>, host: SduiHost) {
    nodes.forEach { if (it.type in known && it.visible(host)) SduiNodeView(it, host, Modifier) }
}

@Composable
internal fun SduiNodeView(n0: SduiNode, host: SduiHost, extra0: Modifier) {
    // colors may come from data: "bg": "{{tab_bg_esim}}" (empty = none)
    val styled = n0.withClass()
    val n = if (styled.bg?.contains("{{") == true) styled.copy(bg = host.fill(styled.bg)) else styled
    // any node with an action is tappable (cards, rows, columns); buttons handle their own tap
    val tapSource = remember { MutableInteractionSource() }
    val extra = if (n.action != null && n.type != "button" && n.type != "icon_button") {
        extra0.imbaHover(tapSource, lift = 2f, grow = 1.02f).clickable(interactionSource = tapSource, indication = null) { host.dispatch(n.action) }
    } else extra0
    when (n.type) {
        "column" -> Column(
            modifier = n.mod(extra),
            verticalArrangement = n.vArrange(),
            horizontalAlignment = n.hAlign(),
        ) { SduiColumnKids(n, host) }
        "row" -> Row(
            modifier = n.mod(extra),
            horizontalArrangement = n.hArrange(),
            verticalAlignment = n.vAlign(),
        ) { SduiRowKids(n, host) }
        "box" -> Box(modifier = n.mod(extra), contentAlignment = n.boxAlign()) { SduiChildren(n, host) }
        "card" -> {
            val shape = RoundedCornerShape((n.radius ?: 24f).dp)
            Surface(
                modifier = n.mod(extra, withPadding = false).imbaPanel(shape, 3.dp),
                shape = shape,
                color = sduiColor(n.bg) ?: MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Column(
                    modifier = Modifier.padding(n.pads()),
                    verticalArrangement = n.vArrange(),
                    horizontalAlignment = n.hAlign(),
                ) { SduiColumnKids(n, host) }
            }
        }
        "scroll" -> SduiScroll(n, host, extra)
        "list" -> SduiApiList(n, host, extra)
        "menu" -> SduiMenu(n, host, extra)
        "grid" -> {
            val cols = (n.columns ?: 2).coerceIn(1, 6)
            val sp = (n.spacing ?: 8f).dp
            Column(modifier = n.mod(extra), verticalArrangement = Arrangement.spacedBy(sp)) {
                n.children.filter { it.type in known && it.visible(host) }.chunked(cols).forEach { rowKids ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(sp)) {
                        rowKids.forEach { SduiNodeView(it, host, Modifier.weight(1f)) }
                        repeat(cols - rowKids.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        "text" -> Text(
            text = host.text(n).let { if (n.caps == true) it.uppercase() else it },
            modifier = if (n.marquee == true) n.mod(extra).basicMarquee(iterations = Int.MAX_VALUE) else n.mod(extra),
            maxLines = if (n.marquee == true) 1 else Int.MAX_VALUE,
            color = sduiColor(n.color) ?: Color.Unspecified,
            fontSize = n.size?.sp ?: TextUnit.Unspecified,
            fontWeight = if (n.bold == true) FontWeight.Bold else null,
            textAlign = when (n.align) { "center" -> TextAlign.Center; "end" -> TextAlign.End; else -> null },
            style = when (n.style) {
                "display" -> MaterialTheme.typography.headlineMedium
                "title" -> MaterialTheme.typography.titleMedium
                "small" -> MaterialTheme.typography.bodySmall
                "label" -> MaterialTheme.typography.labelLarge
                else -> MaterialTheme.typography.bodyMedium
            },
        )
        "button" -> SduiButton(n, host, extra)
        "icon" -> {
            val iconName = host.fill(n.icon.orEmpty())
            if (n.iconPath != null) {
                SduiPathIcon(n.iconPath, n.iconViewport ?: 24f, host.fill(n.spin.orEmpty()) == "1",
                    n.mod(extra).size((n.size ?: 24f).dp), sduiColor(n.color) ?: MaterialTheme.colorScheme.onSurface)
            } else if (isBrandIcon(iconName)) {
                Icon(brandIcon(iconName)!!, contentDescription = null, modifier = n.mod(extra).size((n.size ?: 24f).dp), tint = Color.Unspecified)
            } else if (iconName.startsWith("country:")) {
                // round colored flag with an ink ring (bundled flag-icons), by ISO code: country:FR
                org.olcbox.app.ui.features.locations.components.CountryFlag(iconName.removePrefix("country:"), (n.size ?: 32f).toInt())
            } else sduiIcon(iconName)?.let {
                Icon(it, contentDescription = null, modifier = n.mod(extra).size((n.size ?: 24f).dp), tint = sduiColor(n.color) ?: MaterialTheme.colorScheme.onSurface)
            }
        }
        "marquee" -> {
            // the look comes from the JSON too: speed (dp/s), bg, color, separator, separator_color
            val o = n.options.orEmpty()
            val d = org.olcbox.app.ui.splash.SplashMarqueeConfig()
            org.olcbox.app.ui.splash.SplashMarquee(
                d.copy(
                    items = host.fill(o["items"] ?: "").split("|").map { it.trim() }.filter { it.isNotEmpty() },
                    separator = o["separator"] ?: d.separator,
                    speedDpPerS = o["speed"]?.toFloatOrNull() ?: d.speedDpPerS,
                    background = o["bg"] ?: d.background,
                    text = o["color"] ?: d.text,
                    separatorColor = o["separator_color"] ?: d.separatorColor,
                ),
                n.mod(extra).fillMaxWidth(),
            )
        }
        "lottie" -> SduiLottieView(host.fill(n.url.orEmpty()).trim(), n.value != "once", n.mod(extra))
        "qr" -> {
            val code = host.fill(n.text.orEmpty()).trim()
            if (code.isNotEmpty()) QrCodeView(code, (n.size ?: 200f).toInt(), n.mod(extra))
        }
        "progress" -> {
            val v = host.fill(n.value.orEmpty()).replace(',', '.').toFloatOrNull() ?: 0f
            val mx = host.fill(n.max.orEmpty()).replace(',', '.').toFloatOrNull() ?: 0f
            val frac = if (mx > 0f) (v / mx).coerceIn(0f, 1f) else 0f
            val shape = RoundedCornerShape(50)
            Box(
                n.mod(extra).fillMaxWidth().height((n.size ?: 10f).dp).clip(shape)
                    .background(Color(0xFFF3F0E9))
                    .border(1.5.dp, Color(0xFF111111), shape)
            ) {
                // the colour may come from data ("{{item.traffic_color}}": green -> red as the traffic runs out)
                if (frac > 0f) Box(Modifier.fillMaxHeight().fillMaxWidth(frac).background(sduiColor(host.fill(n.color.orEmpty()).ifBlank { null }) ?: Color(0xFF111111), shape))
            }
        }
        "image" -> SduiImage(n, extra)
        "divider" -> Box(
            n.mod(extra).fillMaxWidth().height((n.size ?: 1f).dp)
                .background(sduiColor(n.color) ?: MaterialTheme.colorScheme.outlineVariant)
        )
        "spacer" -> Spacer(extra.then(Modifier.height((n.height ?: if (n.width != null) 0f else 8f).dp).width((n.width ?: 0f).dp)))
        "banner" -> {
            val shape = RoundedCornerShape((n.radius ?: 16f).dp)
            Surface(
                modifier = n.mod(extra, withPadding = false).fillMaxWidth(),
                shape = shape,
                color = sduiColor(n.bg) ?: MaterialTheme.colorScheme.primaryContainer,
            ) {
                val pad = if (n.padding != null) n.pads() else PaddingValues(12.dp)
                Row(Modifier.padding(pad), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    sduiIcon(n.icon)?.let { Icon(it, contentDescription = null, tint = sduiColor(n.color) ?: MaterialTheme.colorScheme.onPrimaryContainer) }
                    Column(Modifier.weight(1f)) {
                        Text(host.text(n), fontWeight = FontWeight.SemiBold, color = sduiColor(n.color) ?: MaterialTheme.colorScheme.onPrimaryContainer)
                        n.subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = sduiColor(n.color) ?: MaterialTheme.colorScheme.onPrimaryContainer) }
                    }
                }
            }
        }
        "icon_button" -> sduiIcon(n.icon)?.let { img ->
            val src = remember { MutableInteractionSource() }
            androidx.compose.material3.IconButton(onClick = { host.dispatch(n.action) }, modifier = n.mod(extra).imbaHover(src), interactionSource = src) {
                Icon(img, contentDescription = n.text, modifier = Modifier.size((n.size ?: 24f).dp), tint = sduiColor(n.color) ?: MaterialTheme.colorScheme.onSurface)
            }
        }
        "input" -> {
            val key = n.id ?: return
            val password = n.variant == "password"
            ImbaTextField(
                value = host.form[key].orEmpty(),
                onValueChange = { host.form[key] = it },
                label = host.text(n),
                modifier = n.mod(extra).fillMaxWidth(),
                password = password,
                eye = n.options?.get("eye") == "1",
                plain = n.options?.get("plain") == "1",
                fontSize = n.options?.get("font")?.toFloatOrNull(),
                radius = n.options?.get("radius")?.toFloatOrNull(),
                padV = n.options?.get("pad_v")?.toFloatOrNull(),
                padH = n.options?.get("pad_h")?.toFloatOrNull(),
                keyboardType = when (n.variant) {
                    "email" -> androidx.compose.ui.text.input.KeyboardType.Email
                    "password" -> androidx.compose.ui.text.input.KeyboardType.Password
                    "number" -> androidx.compose.ui.text.input.KeyboardType.Number
                    else -> androidx.compose.ui.text.input.KeyboardType.Text
                },
            )
        }
        "widget" -> {
            val w = host.widgets[n.widget ?: ""]
            if (w != null && w.visible()) w.content(n)
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.SduiColumnKids(n: SduiNode, host: SduiHost) {
    n.children.forEach { c ->
        if (c.type in known && c.visible(host)) {
            SduiNodeView(c, host, if (c.weight != null) Modifier.weight(c.weight) else Modifier)
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.SduiRowKids(n: SduiNode, host: SduiHost) {
    n.children.forEach { c ->
        if (c.type in known && c.visible(host)) {
            SduiNodeView(c, host, if (c.weight != null) Modifier.weight(c.weight) else Modifier)
        }
    }
}

/** ⋮ button with a dropdown; `children` are its items (buttons: text/i18n, icon, action). */
@Composable
private fun SduiMenu(n: SduiNode, host: SduiHost, extra: Modifier) {
    var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    Box(n.mod(extra).size(48.dp), contentAlignment = Alignment.Center) {
        val src = remember { MutableInteractionSource() }
        androidx.compose.material3.IconButton(onClick = { open = true }, modifier = Modifier.imbaHover(src), interactionSource = src) {
            Icon(sduiIcon(n.icon) ?: svgIconOrBlank("more"), contentDescription = "Menu", tint = MaterialTheme.colorScheme.onSurface)
        }
        androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            n.children.filter { it.type in known && it.visible(host) }.forEach { item ->
                if (item.type == "divider") {
                    androidx.compose.material3.HorizontalDivider()
                } else {
                    val img = sduiIcon(item.icon)
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(host.text(item)) },
                        leadingIcon = if (img != null) { { Icon(img, contentDescription = null) } } else null,
                        onClick = { open = false; host.dispatch(item.action) },
                    )
                }
            }
        }
    }
}

/** Rows from an API answer (an array of objects at `url`): `children` is the template of one row, {{item.<field>}}. */
@Composable
private fun SduiApiList(n: SduiNode, host: SduiHost, extra: Modifier) {
    val path = host.fill(n.url ?: return)
    val tick = host.data["_v"]
    val localName = path.takeIf { it.startsWith("local:") }?.removePrefix("local:")
    var items by androidx.compose.runtime.remember(path) { androidx.compose.runtime.mutableStateOf<List<Map<String, String>>?>(null) }
    androidx.compose.runtime.LaunchedEffect(path, host.env.loggedIn, tick) {
        if (localName == null) items = org.olcbox.app.ui.auth.ImbaAuth.getList(path)
    }
    // a local source is read during composition, so the node redraws whenever the app's own state changes
    val all = (if (localName != null) host.sources[localName]?.invoke() else items) ?: return
    val list = remember(all, n.options, host.fill(n.options?.get("filter").orEmpty())) { listView(all, n.options, host.fill(n.options?.get("filter").orEmpty())) }
    // pick the first row by default (e.g. the first server) until the user chooses
    val selKey = n.options?.get("select_key")
    val selField = n.options?.get("select_field")
    if (selKey != null && selField != null && host.form[selKey].isNullOrBlank()) {
        list.firstOrNull()?.get(selField)?.let { host.form[selKey] = it }
    }
    Column(modifier = n.mod(extra), verticalArrangement = n.vArrange(), horizontalAlignment = n.hAlign()) {
        if (list.isEmpty() && (n.text != null || n.i18n != null)) {
            Text(host.text(n), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val cols = (n.columns ?: 1).coerceIn(1, 4)
        if (cols == 1) {
            list.forEach { item ->
                val h = host.withData(item.mapKeys { "item." + it.key })
                n.children.forEach { c -> if (c.type in known && c.visible(h)) SduiNodeView(c, h, Modifier) }
            }
        } else {
            list.chunked(cols).forEach { rowItems ->
                Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy((n.spacing ?: 8f).dp)) {
                    rowItems.forEach { item ->
                        val h = host.withData(item.mapKeys { "item." + it.key })
                        Column(Modifier.weight(1f).fillMaxHeight()) {
                            n.children.forEach { c -> if (c.type in known && c.visible(h)) SduiNodeView(c, h, Modifier) }
                        }
                    }
                    repeat(cols - rowItems.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun SduiChildren(n: SduiNode, host: SduiHost) {
    n.children.forEach { c ->
        if (c.type in known && c.visible(host)) SduiNodeView(c, host, Modifier)
    }
}

@Composable
private fun SduiScroll(n: SduiNode, host: SduiHost, extra: Modifier) {
    val own = rememberLazyListState()
    val state = host.scrollState?.takeIf { n.id == "main" } ?: own
    val kids = n.children.filter { it.type in known && it.visible(host) }
    LazyColumn(
        state = state,
        modifier = n.mod(extra, withPadding = false),
        contentPadding = n.pads(),
        horizontalAlignment = n.hAlign(),
        verticalArrangement = n.vArrange(),
    ) {
        kids.forEachIndexed { i, c ->
            val lazy = if (c.type == "widget") host.lazyWidgets[c.widget ?: ""] else null
            if (lazy != null) {
                lazy(this, c)
            } else if (c.type == "widget" && host.widgets[c.widget ?: ""]?.visible?.invoke() != true) {
                // hidden or unknown widget: no row, so no stray gap
            } else {
                item(key = "sdui-$i-${c.id ?: ""}") { SduiNodeView(c, host, Modifier) }
            }
        }
    }
}

@Composable
private fun SduiButton(n: SduiNode, host: SduiHost, extra: Modifier) {
    val ink = Color(0xFF111111)
    val content: @Composable () -> Unit = {
        val brand = brandIcon(n.icon)
        if (brand != null) {
            Icon(brand, contentDescription = null, modifier = Modifier.size(22.dp), tint = Color.Unspecified)
            Spacer(Modifier.width(10.dp))
        } else {
            sduiIcon(n.icon)?.let {
                Icon(it, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
        }
        Text(host.text(n), fontWeight = if (n.bold == false) FontWeight.Normal else FontWeight.Bold)
    }
    val onClick = { host.dispatch(n.action) }
    val shape = RoundedCornerShape((n.radius ?: 24f).dp)
    val src = remember { MutableInteractionSource() }
    val shadowed = n.mod(extra, withPadding = false).imbaHover(src, lift = 2f, grow = 1.03f).let { m ->
        if (n.shadow != null) m.imbaHardShadow(shape, n.shadow.dp, sduiColor(n.shadowColor) ?: ink) else m
    }
    val stroke = n.border?.let { BorderStroke(it.dp, ink) }
    val bg = sduiColor(n.bg)
    val fg = sduiColor(n.color)
    when (n.variant) {
        "tonal" -> FilledTonalButton(onClick = onClick, modifier = shadowed, shape = shape, border = stroke, interactionSource = src, content = { content() })
        "outlined" -> OutlinedButton(onClick = onClick, modifier = shadowed, shape = shape, interactionSource = src, content = { content() })
        "text" -> TextButton(onClick = onClick, modifier = shadowed, interactionSource = src, content = { content() })
        else -> Button(
            onClick = onClick,
            modifier = shadowed,
            interactionSource = src,
            shape = shape,
            border = stroke,
            colors = if (bg != null || fg != null) ButtonDefaults.buttonColors(
                containerColor = bg ?: MaterialTheme.colorScheme.primary,
                contentColor = fg ?: MaterialTheme.colorScheme.onPrimary,
            ) else ButtonDefaults.buttonColors(),
            content = { content() },
        )
    }
}

private val imageCache = mutableMapOf<String, ImageBitmap>()

@Composable
private fun SduiImage(n: SduiNode, extra: Modifier) {
    val url = n.url ?: return
    val bmp by produceState<ImageBitmap?>(imageCache[url], url) {
        if (value == null && sduiUrlAllowed(url)) {
            value = runCatching {
                val client = createProxyHttpClient(requestTimeoutMs = 15_000, socketTimeoutMs = 15_000)
                try {
                    val bytes = client.get(url).bodyAsBytes()
                    if (bytes.size > 4_000_000) null else bytes.decodeToImageBitmap()
                } finally {
                    runCatching { client.close() }
                }
            }.getOrNull()?.also {
                if (imageCache.size > 32) imageCache.clear()
                imageCache[url] = it
            }
        }
    }
    bmp?.let { Image(it, contentDescription = null, modifier = n.mod(extra), contentScale = ContentScale.Fit) }
}

// ---- style helpers ----

@Composable
internal fun sduiColor(s0: String?): Color? {
    if (s0 == null) return null
    val s = if (s0.startsWith("$")) themeColor(s0.drop(1)) ?: return null else s0
    val cs = MaterialTheme.colorScheme
    return when (s) {
        "primary" -> cs.primary
        "onPrimary" -> cs.onPrimary
        "primaryContainer" -> cs.primaryContainer
        "secondaryContainer" -> cs.secondaryContainer
        "surface" -> cs.surface
        "surfaceHigh" -> cs.surfaceContainerHigh
        "surfaceLow" -> cs.surfaceContainerLow
        "background" -> cs.background
        "onSurface" -> cs.onSurface
        "onSurfaceVariant" -> cs.onSurfaceVariant
        "outline" -> cs.outlineVariant
        "error" -> cs.error
        else -> {
            val h = s.removePrefix("#")
            val v = h.toLongOrNull(16)
            when {
                v == null -> null
                h.length == 6 -> Color(0xFF000000 or v)
                h.length == 8 -> Color(v)
                else -> null
            }
        }
    }
}

private fun sduiIcon(name: String?): ImageVector? = svgIcon(name) ?: when (name) {
    "bolt" -> Icons.Rounded.Bolt
    "settings" -> Icons.Outlined.Settings
    "public" -> Icons.Rounded.Public
    "antenna" -> Icons.Rounded.CellTower
    "refresh" -> Icons.Rounded.Refresh
    "close" -> Icons.Rounded.Close
    "add" -> Icons.Rounded.Add
    "home" -> Icons.Rounded.Home
    "person" -> Icons.Rounded.Person
    "account" -> Icons.Outlined.AccountCircle
    "lock" -> Icons.Rounded.Lock
    "info" -> Icons.Rounded.Info
    "bell" -> Icons.Rounded.Notifications
    "link" -> Icons.Rounded.Link
    "paste" -> Icons.Rounded.ContentPaste
    "star" -> Icons.Rounded.Star
    "share" -> Icons.Rounded.Share
    "search" -> Icons.Rounded.Search
    "check" -> Icons.Rounded.Check
    "folder_add" -> Icons.Outlined.CreateNewFolder
    "delete" -> Icons.Outlined.Delete
    else -> null
}

private fun SduiNode.pads(): PaddingValues {
    val all = padding ?: 0f
    return PaddingValues(
        start = (paddingStart ?: paddingH ?: all).dp,
        top = (paddingTop ?: paddingV ?: all).dp,
        end = (paddingEnd ?: paddingH ?: all).dp,
        bottom = (paddingBottom ?: paddingV ?: all).dp,
    )
}

@Composable
private fun SduiNode.mod(extra: Modifier, withPadding: Boolean = true): Modifier {
    // card / banner / button draw their own colored surface; clipping here would also cut the card's hard shadow
    val ownSurface = type == "card" || type == "banner" || type == "button"
    var m = extra
    m = when (fill) {
        "width" -> m.fillMaxWidth()
        "height" -> m.fillMaxHeight()
        "both" -> m.fillMaxSize()
        else -> m
    }
    width?.let { m = m.width(it.dp) }
    height?.let { m = m.height(it.dp) }
    maxWidth?.let { m = m.widthIn(max = it.dp) }
    val c = sduiColor(bg)
    if (c != null && !ownSurface) m = m.clip(RoundedCornerShape((radius ?: 0f).dp)).background(c)
    if (border != null && type != "button" && type != "card") m = m.border(border.dp, Color(0xFF111111), RoundedCornerShape((radius ?: 0f).dp))
    if (withPadding && (padding != null || paddingH != null || paddingV != null || paddingStart != null ||
            paddingEnd != null || paddingTop != null || paddingBottom != null)) m = m.padding(pads())
    return m
}

private fun SduiNode.vArrange(): Arrangement.Vertical {
    val sp = (spacing ?: 0f).dp
    return when (arrange) {
        "center" -> Arrangement.spacedBy(sp, Alignment.CenterVertically)
        "end" -> Arrangement.spacedBy(sp, Alignment.Bottom)
        "between" -> Arrangement.SpaceBetween
        "around" -> Arrangement.SpaceAround
        else -> Arrangement.spacedBy(sp)
    }
}

private fun SduiNode.hArrange(): Arrangement.Horizontal {
    val sp = (spacing ?: 0f).dp
    return when (arrange) {
        "center" -> Arrangement.spacedBy(sp, Alignment.CenterHorizontally)
        "end" -> Arrangement.spacedBy(sp, Alignment.End)
        "between" -> Arrangement.SpaceBetween
        "around" -> Arrangement.SpaceAround
        else -> Arrangement.spacedBy(sp)
    }
}

private fun SduiNode.hAlign(): Alignment.Horizontal = when (align) {
    "center" -> Alignment.CenterHorizontally
    "end" -> Alignment.End
    else -> Alignment.Start
}

private fun SduiNode.vAlign(): Alignment.Vertical = when (align) {
    "center" -> Alignment.CenterVertically
    "end" -> Alignment.Bottom
    else -> Alignment.Top
}

private fun SduiNode.boxAlign(): Alignment = when (align) {
    "center" -> Alignment.Center
    "top_center" -> Alignment.TopCenter
    "top_end" -> Alignment.TopEnd
    "bottom_start" -> Alignment.BottomStart
    "bottom_center" -> Alignment.BottomCenter
    "bottom_end" -> Alignment.BottomEnd
    "center_start" -> Alignment.CenterStart
    "center_end" -> Alignment.CenterEnd
    else -> Alignment.TopStart
}

/** "android" | "desktop" | "ios"; empty = derive from the window shape (desktop when wide, else mobile). */
val LocalSduiPlatform = androidx.compose.runtime.staticCompositionLocalOf { "" }
/** "macos" | "windows" | "linux" | "android" | "ios"; empty when unknown. */
val LocalSduiOs = androidx.compose.runtime.staticCompositionLocalOf { "" }
internal val LocalSduiLoggedIn = androidx.compose.runtime.staticCompositionLocalOf { false }
/** Platform-specific actions (login, cabinet, ...) that the common code cannot perform itself. */
/** Returns true when it handled the action. */
internal val LocalSduiActions = androidx.compose.runtime.staticCompositionLocalOf<(SduiAction) -> Boolean> { { false } }


/** "12.5" / "0.45": two decimals without String.format (not available in common code). */
private fun money(x: Double): String {
    val c = kotlin.math.round(x * 100).toLong()
    return "${c / 100}.${(c % 100).toString().padStart(2, '0')}"
}

/**
 * What a `list` shows: rows get derived fields for the catalog screens (`from` = the cheapest `prices.*`;
 * `label_ru` / `label_en` / `per_gb` for the price rows), then the node options narrow them:
 * countries_only=1 drops regional bundles, filter = search text (country name or code), only = comma separated
 * keys shown while the search is empty (the popular ones), limit = max rows.
 */
private fun listView(rows: List<Map<String, String>>, options: Map<String, String>?, query: String): List<Map<String, String>> {
    var l = rows.map { r ->
        val m = LinkedHashMap(r)
        val prices = r.filterKeys { it.startsWith("prices.") }.values.mapNotNull { it.toDoubleOrNull() }
        if (prices.isNotEmpty()) m["from"] = money(prices.min())
        val gb = r["key"]?.toDoubleOrNull(); val price = r["value"]?.toDoubleOrNull()
        if (gb != null && price != null) {
            val size = if (gb < 1) "${kotlin.math.round(gb * 1000).toLong()}" else (if (gb % 1.0 == 0.0) gb.toLong().toString() else gb.toString())
            m["label_ru"] = if (gb < 1) "$size МБ" else "$size ГБ"
            m["label_en"] = if (gb < 1) "$size MB" else "$size GB"
            m["per_gb"] = if (gb >= 1) money(price / gb) else ""
        }
        m
    }
    if (options == null) return l
    if (options["countries_only"] == "1") l = l.filter { it["flag"] != "🌐" && it["country"] != it["key"] }
    if (options.containsKey("filter")) {
        val q = query.trim().lowercase()
        l = if (q.isEmpty()) {
            val only = options["only"]?.split(',')?.map { it.trim().lowercase() }
            if (only != null) only.mapNotNull { code -> l.firstOrNull { it["key"]?.lowercase() == code } } else l
        } else l.filter { r -> r["country"]?.lowercase()?.contains(q) == true || r["key"]?.lowercase() == q }
    }
    options["limit"]?.toIntOrNull()?.let { l = l.take(it) }
    return l
}
