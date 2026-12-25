/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.models.item

/** Keeps the entries used last, at most [entries] of them and together at most [weight], but always the newest one. */
class WeightedCache<K : Any, V : Any>(private val entries: Int, private val weight: Int, private val weigh: (V) -> Int) {
    private val map = LinkedHashMap<K, V>(64, 0.75f, true)
    var total = 0L
        private set
    val size get() = map.size
    val values: Collection<V> get() = map.values

    operator fun get(key: K): V? = map[key]

    fun clear() {
        map.clear()
        total = 0L
    }

    operator fun set(key: K, value: V) {
        map.put(key, value)?.let { total -= weigh(it) }
        total += weigh(value)
        val eldest = map.entries.iterator()
        while (map.size > 1 && (map.size > entries || total > weight)) {
            total -= weigh(eldest.next().value)
            eldest.remove()
        }
    }
}
