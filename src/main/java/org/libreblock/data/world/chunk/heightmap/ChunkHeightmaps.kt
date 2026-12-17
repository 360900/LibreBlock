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

package org.libreblock.data.world.chunk.heightmap

import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.chunk.ChunkSize.SECTION_MAX_Y
import org.libreblock.data.world.chunk.ChunkSize.SECTION_WIDTH_X
import org.libreblock.data.world.chunk.ChunkSize.SECTION_WIDTH_Z
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.positions.InChunkPosition
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.tags.MinecraftTagTypes

/** The six client heightmaps of a chunk, stored as height above min_y (h = first free Y - min_y). */
class ChunkHeightmaps(
    private val chunk: Chunk,
) {
    private val maps = arrayOfNulls<IntArray>(TYPES)
    private val minY = chunk.world.dimension.minY
    private var overlayRevision = -1
    private var overlayLoaded = -1

    /** Changes whenever blocks or stored heightmaps change; the debug overlay cache compares it. */
    var revision = 0
        private set

    init {
        for (type in TRACKED) {
            maps[type] = IntArray(SECTION_WIDTH_X * SECTION_WIDTH_Z)
        }
    }

    operator fun get(type: Int): IntArray? = maps[type]

    /** Applies received heightmaps (a `null` value is a wrong array length) in ascending type id. */
    fun apply(received: Map<Int, IntArray?>) {
        revision++
        for (type in received.keys.sorted()) {
            val data = received[type]
            if (data != null) {
                maps[type] = data
            } else {
                recompute(type)
            }
        }
    }

    /** Debug heightmap overlay: computes types 0 and 2 from the blocks when they changed since the last call. */
    fun updateOverlay() {
        if (overlayRevision == revision && overlayLoaded == chunk.loaded) return
        computeOverlay()
    }

    /** Debug heightmap overlay: computes types 0 and 2 from the blocks, setting only columns with a matching block. */
    fun computeOverlay() {
        recompute(0)
        recompute(2)
        overlayRevision = revision
        overlayLoaded = chunk.loaded
    }

    fun onBlockChange(position: InChunkPosition) {
        revision++
        for (type in TRACKED) {
            recomputeColumn(type, position.x, position.z)
        }
    }

    private fun recompute(type: Int) {
        val map = maps[type] ?: IntArray(SECTION_WIDTH_X * SECTION_WIDTH_Z)
        maps[type] = map
        for (z in 0 until SECTION_WIDTH_Z) {
            for (x in 0 until SECTION_WIDTH_X) {
                recomputeColumn(type, x, z, map, keepEmpty = true)
            }
        }
    }

    private fun recomputeColumn(type: Int, x: Int, z: Int) {
        val map = maps[type] ?: return
        recomputeColumn(type, x, z, map, keepEmpty = false)
    }

    private fun recomputeColumn(type: Int, x: Int, z: Int, map: IntArray, keepEmpty: Boolean) {
        for (sectionHeight in chunk.sections.highest downTo chunk.sections.lowest) {
            val section = chunk[sectionHeight] ?: continue
            if (section.blocks.count == 0) continue
            for (y in SECTION_MAX_Y downTo 0) {
                if (!occupied(type, section.blocks[InSectionPosition(x, y, z)])) continue
                map[(z shl 4) or x] = sectionHeight * 16 + y - minY + 1
                return
            }
        }
        if (!keepEmpty) {
            map[(z shl 4) or x] = 0
        }
    }

    private fun occupied(type: Int, state: BlockState?): Boolean {
        if (state == null) return false
        return when (type) {
            0, 1 -> true
            2, 3 -> inTag(TAG_MOTION, state)
            4 -> inTag(TAG_MOTION, state) || state.hasFluid()
            5 -> inTag(TAG_MOTION_NO_LEAVES, state) || state.hasFluid()
            else -> false
        }
    }

    private fun inTag(tag: ResourceLocation, state: BlockState): Boolean {
        val tags = chunk.world.session.tags ?: return false
        return tags.isIn(MinecraftTagTypes.BLOCK, tag, state.block)
    }

    private fun BlockState.hasFluid() = BlockStateFlags.FLUID in flags

    companion object {
        const val TYPES = 6
        val TRACKED = intArrayOf(1, 3, 4, 5)
        val TAG_MOTION = ResourceLocation("minecraft", "blocks_motion_in_heightmap")
        val TAG_MOTION_NO_LEAVES = ResourceLocation("minecraft", "blocks_motion_in_heightmap_no_leaves")

        fun bits(height: Int): Int = Int.SIZE_BITS - height.countLeadingZeroBits()
        fun valueCount(bits: Int): Int = Long.SIZE_BITS / bits
        fun longCount(height: Int): Int = (SECTION_WIDTH_X * SECTION_WIDTH_Z + valueCount(bits(height)) - 1) / valueCount(bits(height))
    }
}
