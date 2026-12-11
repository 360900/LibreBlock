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

import org.libreblock.protocol.protocol.buffers.play.FurnaceRecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.RecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.ShapedRecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.ShapelessRecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.SlotDisplay
import kotlin.math.floor

/** Shaped placement (rule 37) and the ghost cells of a reply (rules 38 and 39). */
object GhostRecipePlacement {

    /** Calls [place] with the grid index of every placed ingredient; a grid index past [limit] is an error. */
    fun <T> shaped(gridWidth: Int, gridHeight: Int, width: Int, height: Int, ingredients: List<T>, limit: Int = gridWidth * gridHeight, place: (Int, T) -> Unit) {
        if (ingredients.isEmpty()) return
        var next = 0
        var index = 0
        val centeredX = width < gridWidth / 2.0f
        val start = floor(gridWidth / 2.0f - width / 2.0f).toInt()
        val end = if (centeredX) start + width else width
        var y = 0
        while (y < gridHeight) {
            if (height < gridHeight / 2.0f && floor(gridHeight / 2.0f - height / 2.0f) > y) {
                index += gridWidth
                y++
            }
            for (x in 0 until gridWidth) {
                if (next >= ingredients.size) return
                val take = if (centeredX) x >= start && x < start + width else x < width
                if (take) {
                    check(index in 0 until limit) { "Ghost recipe grid index $index outside the grid" }
                    place(index, ingredients[next++])
                } else if (x == end) {
                    index += gridWidth - x
                    break
                }
                index++
            }
            y++
        }
    }

    /** The ghost cells of a reply as (menu slot, slot display); the result goes to [resultSlot]. */
    fun cells(display: RecipeDisplay, type: RecipeBookTypes, gridWidth: Int, gridHeight: Int, fuelEmpty: Boolean): List<Pair<Int, SlotDisplay>> {
        val cells = ArrayList<Pair<Int, SlotDisplay>>()
        if (type.furnace) {
            cells += Pair(2, display.result)
            if (display is FurnaceRecipeDisplay) {
                cells += Pair(0, display.ingredient)
                if (fuelEmpty) cells += Pair(1, display.fuel)
            }
            return cells
        }
        cells += Pair(0, display.result)
        when (display) {
            is ShapedRecipeDisplay -> shaped(gridWidth, gridHeight, display.width, display.height, display.ingredients) { index, ingredient -> cells += Pair(index + 1, ingredient) }
            is ShapelessRecipeDisplay -> for (index in 0 until minOf(display.ingredients.size, gridWidth * gridHeight)) cells += Pair(index + 1, display.ingredients[index])
            else -> Unit
        }
        return cells
    }
}
