/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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
package org.libreblock.recipes.book

import org.libreblock.data.container.stack.ItemStack

/** The recipe toast's (station, result) pairs and timing (rule 31), in visible-time milliseconds. */
class RecipeToast(station: ItemStack?, result: ItemStack?) {
    val pairs = mutableListOf(Pair(station, result))
    private var changed = false
    private var lastChanged = 0L

    fun add(station: ItemStack?, result: ItemStack?) {
        pairs += Pair(station, result)
        changed = true
    }

    /** Updates at visible time [time]; true while the toast wants to show. */
    fun update(time: Long, multiplier: Double): Boolean {
        if (changed) {
            lastChanged = time
            changed = false
        }
        return time - lastChanged < 5000.0 * multiplier
    }

    fun pair(time: Long, multiplier: Double) = pairs[RecipeBookLayout.toastPair(time, pairs.size, multiplier)]
}
