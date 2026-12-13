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

import org.libreblock.data.world.chunk.light.engine.CheckSet.Companion.mix
import java.util.concurrent.ConcurrentHashMap

/** Thread safe map from packed positions, stored under the [mix] of the key: a bijection that spreads keys whose [Long.hashCode] collides, such as columns with equal x xor z. */
class ConcurrentLongMap<V : Any> {
    private val map = ConcurrentHashMap<Long, V>()

    val size get() = map.size

    fun isEmpty() = map.isEmpty()

    operator fun get(key: Long): V? = map[mix(key)]

    operator fun set(key: Long, value: V) {
        map[mix(key)] = value
    }

    operator fun contains(key: Long) = map.containsKey(mix(key))

    fun remove(key: Long): V? = map.remove(mix(key))

    fun clear() = map.clear()
}
