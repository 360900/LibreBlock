/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.registries.statistics

import org.libreblock.data.registries.identified.ResourceLocation
import java.util.concurrent.ConcurrentHashMap

/**
 * The local player's statistic values by statistic type and key (spec ui/advancements-stats statements 31 and 32).
 * Keys are blocks, items and entity types, or the protocol id of a custom statistic.
 */
class StatisticsCounter {
    private val values: MutableMap<Pair<ResourceLocation, Any>, Int> = ConcurrentHashMap()
    var listener: (() -> Unit)? = null

    operator fun get(type: ResourceLocation, key: Any) = values[Pair(type, key)] ?: 0

    operator fun set(type: ResourceLocation, key: Any, value: Int) {
        values[Pair(type, key)] = value
    }

    fun update(statistics: Map<Statistic, Map<Any, Int>>) {
        for ((type, entries) in statistics) {
            for ((key, value) in entries) this[type.identifier, key] = value
        }
        listener?.invoke()
    }

    /** Keys that have a value for [type]. */
    fun keys(type: ResourceLocation) = values.keys.filter { it.first == type }.map { it.second }
}
