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

package org.libreblock.data.world.chunk.light

import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.chunk.light.engine.LightRules
import org.libreblock.data.world.positions.InSectionPosition

/** Per column sky source height of a chunk, spec `light/engine` section 8: cells at or above it are sky sources. */
class SkySources(private val chunk: Chunk) {
    private val minY = chunk.world.dimension.minY
    private val maxY = chunk.world.dimension.maxY
    private val heights = IntArray(256) { minY - 1 }

    /** Source height of a column, `Int.MIN_VALUE` when it is open to below the world. */
    operator fun get(x: Int, z: Int): Int {
        val height = heights[(z shl 4) or x]
        return if (height == minY - 1) Int.MIN_VALUE else height
    }

    fun highest(): Int {
        var highest = Int.MIN_VALUE
        for (z in 0 until 16) for (x in 0 until 16) highest = maxOf(highest, this[x, z])
        return highest
    }

    private fun state(x: Int, y: Int, z: Int): BlockState? {
        if (y < minY || y > maxY) return null
        return chunk[y shr 4]?.blocks?.get(InSectionPosition(x, y and 0x0F, z))
    }

    /** Recomputes every column from the chunk's sections, 8.3; never in the middle of an engine run. */
    fun recalculate() = synchronized(chunk.world.light) {
        val minSection = chunk.world.dimension.minSection
        var highest = chunk.world.dimension.maxSection
        while (highest >= minSection && chunk[highest].let { it == null || it.blocks.isEmpty }) highest--
        for (z in 0 until 16) for (x in 0 until 16) {
            heights[(z shl 4) or x] = if (highest < minSection) minY - 1 else scan(x, z, highest, minSection)
        }
    }

    private fun scan(x: Int, z: Int, highest: Int, minSection: Int): Int {
        var upper: BlockState? = null
        for (sy in highest downTo minSection) {
            val blocks = chunk[sy]?.blocks
            if (blocks == null || blocks.isEmpty) {
                upper = null
                continue
            }
            for (ly in 15 downTo 0) {
                val lower = blocks[InSectionPosition(x, ly, z)]
                if (LightRules.occluded(upper, lower)) return sy * 16 + ly + 1
                upper = lower
            }
        }
        return minY - 1
    }

    /** Updates a column after a block change at height [y], 8.4; never in the middle of an engine run. */
    fun onBlockChange(x: Int, y: Int, z: Int): Unit = synchronized(chunk.world.light) {
        val index = (z shl 4) or x
        val previous = heights[index]
        if (y + 1 < previous) return
        heights[index] = edge(x, z, y + 1, previous) ?: edge(x, z, y, previous) ?: return
    }

    private fun edge(x: Int, z: Int, edge: Int, previous: Int): Int? {
        val occluded = LightRules.occluded(state(x, edge, z), state(x, edge - 1, z))
        if (occluded && edge > previous) return edge
        if (!occluded && edge == previous) return search(x, z, edge - 1)
        return null
    }

    private fun search(x: Int, z: Int, start: Int): Int {
        var y = start
        var upper = state(x, y, z)
        while (y - 1 >= minY - 1) {
            val lower = state(x, y - 1, z)
            if (LightRules.occluded(upper, lower)) return y
            upper = lower
            y--
        }
        return minY - 1
    }
}
