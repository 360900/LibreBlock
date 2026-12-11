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

package org.libreblock.data.world.container.block.occlusion

import de.bixilon.kutil.bit.set.ArrayBitSet
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.cube.CubeDirections
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.container.block.BlockSectionDataProvider
import org.libreblock.data.world.positions.InSectionPosition

object SectionOcclusionTracer {
    private val QUEUE = ThreadLocal.withInitial { IntArray(ChunkSize.BLOCKS_PER_SECTION) }

    fun calculateFast(provider: BlockSectionDataProvider): BooleanArray? {
        if (provider.fullOpaqueCount < ChunkSize.SECTION_WIDTH_X * ChunkSize.SECTION_WIDTH_Z) {
            // When there are less than 256 blocks set, you will always be able to look from one side to another
            return SectionOcclusion.NOT_OCCLUDED
        }
        if (provider.fullOpaqueCount == ChunkSize.BLOCKS_PER_SECTION) {
            return SectionOcclusion.ALL_OCCLUDED
        }

        val min = provider.minPosition
        val max = provider.maxPosition
        if (min.x > 0 && min.y > 0 && min.z > 0 && max.x < ChunkSize.SECTION_MAX_X && max.y < ChunkSize.SECTION_MAX_Y && max.z < ChunkSize.SECTION_MAX_Z) {
            // blocks are only set in inner section, no blocking of any side possible.
            return SectionOcclusion.NOT_OCCLUDED
        }

        return null
    }

    fun calculate(provider: BlockSectionDataProvider): BooleanArray {
        calculateFast(provider)?.let { return it }

        return calculateOcclusion(provider.fullOpaque.trace(QUEUE.get()))
    }

    private fun faces(index: Int): Int {
        val x = (index shr InSectionPosition.SHIFT_X) and InSectionPosition.MASK_X
        val y = (index shr InSectionPosition.SHIFT_Y) and InSectionPosition.MASK_Y
        val z = (index shr InSectionPosition.SHIFT_Z) and InSectionPosition.MASK_Z
        var faces = 0
        if (y == 0) faces = faces or (1 shl Directions.O_DOWN)
        if (y == ChunkSize.SECTION_MAX_Y) faces = faces or (1 shl Directions.O_UP)
        if (z == 0) faces = faces or (1 shl Directions.O_NORTH)
        if (z == ChunkSize.SECTION_MAX_Z) faces = faces or (1 shl Directions.O_SOUTH)
        if (x == 0) faces = faces or (1 shl Directions.O_WEST)
        if (x == ChunkSize.SECTION_MAX_X) faces = faces or (1 shl Directions.O_EAST)
        return faces
    }

    /**
     * Flood fills (6 neighbours) the non opaque blocks from every border block
     * @return for each fill, the faces it touched (bit mask of direction ordinals)
     */
    private fun ArrayBitSet.trace(queue: IntArray): IntArray {
        val visited = BooleanArray(ChunkSize.BLOCKS_PER_SECTION)
        val fills = IntArray(ChunkSize.BLOCKS_PER_SECTION)
        var count = 0

        for (start in 0 until ChunkSize.BLOCKS_PER_SECTION) {
            if (visited[start] || this[start] || faces(start) == 0) continue
            var head = 0
            var tail = 0
            var touched = 0
            visited[start] = true
            queue[tail++] = start
            while (head < tail) {
                val index = queue[head++]
                val faces = faces(index)
                touched = touched or faces
                for (direction in Directions.VALUES) {
                    if (faces and (1 shl direction.ordinal) != 0) continue
                    val neighbour = index + OFFSETS[direction.ordinal]
                    if (visited[neighbour] || this[neighbour]) continue
                    visited[neighbour] = true
                    queue[tail++] = neighbour
                }
            }
            fills[count++] = touched
        }

        return fills.copyOf(count)
    }

    private fun calculateOcclusion(fills: IntArray): BooleanArray {
        val occlusion = BooleanArray(CubeDirections.CUBE_DIRECTION_COMBINATIONS) { true }
        for ((index, pair) in CubeDirections.PAIRS.withIndex()) {
            val mask = (1 shl pair.a.ordinal) or (1 shl pair.b.ordinal)
            for (fill in fills) {
                if (fill and mask != mask) continue
                occlusion[index] = false
                break
            }
        }
        return occlusion
    }

    private val OFFSETS = intArrayOf(-InSectionPosition.Y, InSectionPosition.Y, -InSectionPosition.Z, InSectionPosition.Z, -InSectionPosition.X, InSectionPosition.X)


    inline fun BlockState?.isFullyOpaque(): Boolean {
        if (this == null) return false
        return BlockStateFlags.FULL_OPAQUE in flags
    }
}
