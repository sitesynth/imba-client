package org.olcbox.app.ui.features.home

import org.olcbox.app.data.model.EngineType
import org.olcbox.app.ui.features.locations.LocationItem

/**
 * Pairs each city of the list with its WDTT channel for «Обход блокировок».
 * Nothing in the data links them: the channels are named in Russian ("IMBA Лиссабон (WDTT)"), the cities
 * in English ("🇵🇹 Lisbon"), and every city shares one entry server. So the names are matched, through
 * [RU_TO_EN] — a new city with a WDTT channel needs a line there (unless the server names both the same).
 */
internal object WdttCities {
    private val RU_TO_EN = mapOf(
        "лиссабон" to "lisbon",
        "берлин" to "berlin",
        "прага" to "prague",
        "патры" to "patras",
        "джексонвилл" to "jacksonville",
        "амстердам" to "amsterdam",
    )

    private val TAG = Regex("\\(\\s*(WDTT|VK-TURN)\\s*\\)", RegexOption.IGNORE_CASE)
    private val BRAND = Regex("^\\s*IMBA\\s+", RegexOption.IGNORE_CASE)

    /** "IMBA Лиссабон (WDTT)" and "🇵🇹 Lisbon" both → "lisbon". */
    private fun key(name: String): String {
        val n = name.replace(TAG, "").replace(BRAND, "")
            .filter { it.isLetter() || it == ' ' || it == '-' }
            .trim().lowercase()
        return RU_TO_EN[n] ?: n
    }

    fun isWdtt(l: LocationItem) = l.config?.engine == EngineType.VkTurn && l.config?.vkturn?.usesWdtt() == true

    /** City storage id → its WDTT channel's storage id (the last copy: a re-imported link is the newest). */
    fun match(locations: List<LocationItem>): Map<String, String> {
        val wdttByKey = locations.filter(::isWdtt).associate { key(it.fullName) to it.storageId }
        return locations.filter { it.config?.engine != EngineType.VkTurn }
            .mapNotNull { city -> wdttByKey[key(city.fullName)]?.let { city.storageId to it } }
            .toMap()
    }
}
