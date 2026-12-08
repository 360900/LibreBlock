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

package org.libreblock.gui.rendering.light.ao

import org.libreblock.data.direction.Directions
import org.libreblock.data.world.chunk.ChunkSection
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.gui.rendering.light.ao.AmbientOcclusionUtil.applyBottom
import org.libreblock.gui.rendering.light.ao.AmbientOcclusionUtil.applyEast
import org.libreblock.gui.rendering.light.ao.AmbientOcclusionUtil.applyNorth
import org.libreblock.gui.rendering.light.ao.AmbientOcclusionUtil.applySouth
import org.libreblock.gui.rendering.light.ao.AmbientOcclusionUtil.applyTop
import org.libreblock.gui.rendering.light.ao.AmbientOcclusionUtil.applyWest

class AmbientOcclusion(
    val section: ChunkSection,
) {
    private var input = Array(Directions.SIZE) { IntArray(AmbientOcclusionUtil.LEVELS) }
    private var output = Array(Directions.SIZE) { AmbientOcclusionUtil.EMPTY }
    private var dirty = 0x00


    fun apply(direction: Directions, position: InSectionPosition): IntArray {
        val mask = 1 shl direction.ordinal
        if (dirty and mask != 0) return output[direction.ordinal] // already calculated

        val input = input[direction.ordinal]

        dirty = dirty or mask
        val output = when (direction) {
            Directions.DOWN -> applyBottom(section, position, input)
            Directions.UP -> applyTop(section, position, input)

            Directions.NORTH -> applyNorth(section, position, input)
            Directions.SOUTH -> applySouth(section, position, input)

            Directions.WEST -> applyWest(section, position, input)
            Directions.EAST -> applyEast(section, position, input)
        }
        this.output[direction.ordinal] = output

        return output
    }

    fun clear() {
        dirty = 0x00
    }
}
