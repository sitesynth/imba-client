package org.olcbox.app.ui.features.home

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.olcbox.app.ui.features.locations.LocationItem
import org.olcbox.app.ui.splash.SplashDisk

/**
 * The user's own order of the servers (dragged in the list), kept by server NAME — a subscription refresh
 * gives the servers new storage ids, but «Amsterdam» stays «Amsterdam». Names not in the order keep their
 * place after the ordered ones.
 */
object LocationOrder {
    private const val FILE = "location_order"

    private val _names = MutableStateFlow(
        SplashDisk.read(FILE)?.decodeToString()?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
    )
    val names: StateFlow<List<String>> = _names

    fun key(item: LocationItem): String =
        org.olcbox.app.util.parseEmojiAndName(item.fullName).second.trim().ifEmpty { item.fullName }

    /** [items] in the saved order (stable: unknown names after the known ones, in their own order). */
    fun apply(items: List<LocationItem>, order: List<String> = _names.value): List<LocationItem> {
        if (order.isEmpty()) return items
        val rank = order.withIndex().associate { (i, n) -> n to i }
        return items.sortedBy { rank[key(it)] ?: Int.MAX_VALUE }
    }

    /** Moves [draggedId] to [targetId]'s place within [visible] (the list as shown) and saves the result. */
    fun move(visible: List<LocationItem>, draggedId: String, targetId: String) {
        val list = visible.toMutableList()
        val from = list.indexOfFirst { it.storageId == draggedId }
        val to = list.indexOfFirst { it.storageId == targetId }
        if (from < 0 || to < 0 || from == to) return
        list.add(to, list.removeAt(from))
        val shown = list.map { key(it) }.distinct()
        // keep names saved earlier that are not on screen now (another subscription, a hidden group)
        val merged = shown + _names.value.filter { it !in shown }
        _names.value = merged
        SplashDisk.write(FILE, merged.joinToString("\n").encodeToByteArray())
    }
}
