package org.olcbox.app.ui.features.home

import org.olcbox.app.data.model.EngineType
import org.olcbox.app.ui.features.locations.LocationItem
import org.olcbox.app.remote.AppConfig
import org.olcbox.app.ui.sdui.themeColor
import org.olcbox.app.util.IsoTime

/**
 * Rows for the JSON node `list` with url "local:subscriptions": one per subscription of the account, every value
 * already formatted, so the block is described entirely in JSON (layout, icons, colours) and the app only supplies data.
 *
 * Fields: plan, plan_icon, unlimited ("1"/""), used, total, left_text, left_pct (0..100), traffic_color,
 * updated ("01.12 22:15"), interval ("1 ч"), expires ("08.08.2027"), url.
 * Thresholds and colours come from config.json: numbers traffic_warn_pct (50) / traffic_low_pct (20) / traffic_crit_pct (5),
 * colour tokens traffic_ok / traffic_warn / traffic_low / traffic_crit; map "plan_icons" (plan name -> icon).
 */
internal fun subscriptionRows(locations: List<LocationItem>, plan: String, russian: Boolean): List<Map<String, String>> {
    val seen = LinkedHashMap<String, LocationItem>()
    for (l in locations) {
        val url = l.subscriptionUrl?.trim().orEmpty()
        if (url.isEmpty() || url == FREE_SERVERS_URL || l.config?.engine == EngineType.VkTurn) continue
        seen.putIfAbsent(url, l)
    }
    return seen.map { (url, l) ->
        val sub = l.metadata?.subscription
        val used = sub?.used?.takeIf { it.isNotBlank() }
        val total = sub?.available?.takeIf { it.isNotBlank() }
        val u = parseTraffic(used)
        val t = parseTraffic(total)
        val limited = u != null && t != null && t > 0L
        val leftBytes = if (limited) (t!! - u!!).coerceAtLeast(0L) else 0L
        val leftPct = if (limited) ((leftBytes * 100L) / t!!).toInt().coerceIn(0, 100) else 100
        val warn = AppConfig.number("traffic_warn_pct", 50.0).toInt()
        val low = AppConfig.number("traffic_low_pct", 20.0).toInt()
        val crit = AppConfig.number("traffic_crit_pct", 5.0).toInt()
        val colorToken = when {
            !limited -> "traffic_ok"
            leftPct > warn -> "traffic_ok"
            leftPct > low -> "traffic_warn"
            leftPct > crit -> "traffic_low"
            else -> "traffic_crit"
        }
        val updated = sub?.lastRefreshAtEpochMs?.let {
            val f = IsoTime.formatLocalDateTime(it)           // dd.MM.yyyy HH:mm:ss
            if (f.length >= 16) f.substring(0, 5) + " " + f.substring(11, 16) else f
        }.orEmpty()
        mapOf(
            "plan" to plan,
            "plan_icon" to (AppConfig.mapValue("plan_icons", plan) ?: AppConfig.mapValue("plan_icons", "_default") ?: "bolt"),
            "unlimited" to if (limited) "" else "1",
            "used" to (used ?: ""),
            "total" to (total ?: ""),
            "left_text" to if (limited) formatLeft(leftBytes) else "",
            "left_pct" to leftPct.toString(),
            "traffic_color" to (themeColor(colorToken) ?: "#55DB9C"),
            "updated" to updated,
            "interval" to (sub?.updateIntervalHours?.let { if (russian) "$it ч" else "$it h" } ?: ""),
            "expires" to (sub?.expiresAtEpochMs?.let { IsoTime.formatLocalDate(it) } ?: ""),
            "url" to url,
        )
    }
}

private fun formatLeft(bytes: Long): String {
    val gb = bytes / (1024.0 * 1024.0 * 1024.0)
    return if (gb >= 1.0) "${(gb * 10).toLong() / 10.0} GB" else "${bytes / (1024L * 1024L)} MB"
}

/** "230,4 GB" / "1.5 TB" / "512 MB" -> bytes; null for ∞ / unlimited / unparseable. */
private fun parseTraffic(raw: String?): Long? {
    val text = raw?.trim()?.lowercase() ?: return null
    if (text.isEmpty() || text.contains("∞") || text.contains("unlim")) return null
    val m = Regex("([0-9]+(?:[.,][0-9]+)?)\\s*([kmgtp]?i?b)?").find(text) ?: return null
    val n = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
    val mult = when {
        m.groupValues[2].startsWith("t") -> 1024.0 * 1024 * 1024 * 1024
        m.groupValues[2].startsWith("g") -> 1024.0 * 1024 * 1024
        m.groupValues[2].startsWith("m") -> 1024.0 * 1024
        m.groupValues[2].startsWith("k") -> 1024.0
        else -> 1.0
    }
    return (n * mult).toLong()
}
