/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.chunk.mesher.fluid

import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.flags.FaceShape
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.state.isAir

/** Fluid face occlusion, see spec `fluid/client-rendering` rules 7, 8 and 11. */
object FluidCulling {
    private val OVERLAY = buildSet {
        add("glass"); add("tinted_glass"); add("ice"); add("frosted_ice"); add("brittle_ice"); add("blue_ice"); add("slime_block"); add("honey_block")
        for (color in listOf("white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black")) add("${color}_stained_glass")
        for (waxed in listOf("", "waxed_")) for (age in listOf("", "exposed_", "weathered_", "oxidized_")) add("$waxed${age}copper_grate")
        for (wood in listOf("oak", "spruce", "birch", "jungle", "acacia", "cherry", "dark_oak", "pale_oak", "mangrove", "red_poplar", "orange_poplar", "yellow_poplar", "azalea", "flowering_azalea")) add("${wood}_leaves")
    }

    /** Whether [state] hides the fluid face toward [direction] of a fluid with [height] (rule 7). */
    fun occludes(direction: Directions, height: Float, state: BlockState?): Boolean {
        if (state.isAir()) return false
        val flags = state.stateFlags ?: return BlockStateFlags.FULL_OPAQUE in state.flags && (direction != Directions.UP || height == 1.0f)
        val face = flags.face(direction.inverted.ordinal)
        if (face.empty) return false
        if (face.isFull) return direction != Directions.UP || height == 1.0f
        val fluid = when (direction) {
            Directions.UP -> if (height < 1.0f - 1.0E-7f) return false else UNIT
            Directions.DOWN -> UNIT
            else -> FaceShape(listOf(FaceShape.Rect(0.0, 0.0, 1.0, height.toDouble())))
        }
        return face.covers(fluid)
    }

    /** Whether the fluid's own block [state] covers its face toward [direction] (rule 8). */
    fun selfOccludes(state: BlockState, direction: Directions) = occludes(direction.inverted, 1.0f, state)

    /** Whether a water side next to [state] uses the overlay sprite (rule 11). */
    fun overlay(state: BlockState?): Boolean {
        val block = state?.block?.identifier ?: return false
        return block.namespace == "minecraft" && block.path in OVERLAY
    }

    private val UNIT = FaceShape(listOf(FaceShape.Rect(0.0, 0.0, 1.0, 1.0)))
}
