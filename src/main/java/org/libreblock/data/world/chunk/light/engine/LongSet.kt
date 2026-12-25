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

package org.libreblock.data.world.chunk.light.engine

/** Set of packed positions without boxing, see [LongMap]; iteration order is unspecified. */
class LongSet private constructor(@PublishedApi internal val map: LongMap<Unit>) {

    constructor(capacity: Int = 16) : this(LongMap(capacity))

    val size get() = map.size

    fun isEmpty() = map.isEmpty()

    operator fun contains(key: Long) = key in map

    fun add(key: Long) = map.put(key, Unit) == null

    fun remove(key: Long) = map.remove(key) != null

    operator fun plusAssign(key: Long) {
        map[key] = Unit
    }

    operator fun minusAssign(key: Long) {
        map.remove(key)
    }

    fun addAll(other: LongSet) = other.forEach { map[it] = Unit }

    fun clear() = map.clear()

    fun copy() = LongSet(map.copy())

    fun toArray() = map.keys

    fun toSet() = toArray().toSet()

    inline fun forEach(action: (key: Long) -> Unit) = map.forEach { key, _ -> action(key) }
}
