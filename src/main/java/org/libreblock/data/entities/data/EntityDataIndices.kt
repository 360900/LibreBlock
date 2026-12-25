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

package org.libreblock.data.entities.data

import java.util.Collections

/** The index of each field, also held in an array by [EntityDataField.id]. */
class EntityDataIndices : AbstractMutableMap<EntityDataField, Int>() {
    private val map = LinkedHashMap<EntityDataField, Int>()

    @Volatile
    private var indices = IntArray(0)

    override val entries: MutableSet<MutableMap.MutableEntry<EntityDataField, Int>> = Collections.unmodifiableSet(map.entries)

    override fun put(key: EntityDataField, value: Int): Int? = synchronized(map) {
        val previous = indices
        indices = previous.copyOf(maxOf(previous.size, EntityDataField.count)).apply {
            fill(-1, previous.size)
            this[key.id] = value
        }
        map.put(key, value)
    }

    override fun get(key: EntityDataField): Int? = map[key]

    /** The index of [field], or -1. */
    fun index(field: EntityDataField): Int {
        val indices = indices
        return if (field.id < indices.size) indices[field.id] else -1
    }
}
