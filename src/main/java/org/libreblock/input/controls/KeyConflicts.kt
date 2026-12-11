/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.input.controls

object KeyConflicts {

    class Entry<T>(val name: T, val keys: Any, val bound: Boolean, val isDefault: Boolean)

    /**
     * A bound binding conflicts with every other binding on the same keys, unless both are at their defaults.
     * Returns, for each conflicting binding, the others in list order.
     */
    fun <T> find(entries: List<Entry<T>>): Map<T, List<T>> {
        val result: MutableMap<T, List<T>> = mutableMapOf()
        for (entry in entries) {
            if (!entry.bound) continue
            val others = entries.filter { it !== entry && it.keys == entry.keys && !(it.isDefault && entry.isDefault) }.map { it.name }
            if (others.isNotEmpty()) result[entry.name] = others
        }
        return result
    }
}
