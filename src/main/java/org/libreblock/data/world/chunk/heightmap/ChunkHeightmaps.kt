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
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.state.isAir
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.world.chunk.ChunkSize.SECTION_MAX_Y
import org.libreblock.data.world.chunk.ChunkSize.SECTION_WIDTH_X
import org.libreblock.data.world.chunk.ChunkSize.SECTION_WIDTH_Z
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.positions.InChunkPosition
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag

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

    /** Scans down from the top of the highest section with non-air blocks; empty and missing sections below it read as air. */
    private fun recomputeColumn(type: Int, x: Int, z: Int, map: IntArray, keepEmpty: Boolean) {
        val air = if (type == 0 || type == 1 || chunk.world.session.tags == null) null else (chunk.world.session.registries as Registries?)?.block?.get(AIR)
        // looked up once for the column
        val tag = when (type) {
            2, 3, 4 -> tag(TAG_MOTION)
            5 -> tag(TAG_MOTION_NO_LEAVES)
            else -> null
        }
        val airOccupies = occupied(type, null, air, tag)
        var top = chunk.sections.highest
        while (top >= chunk.sections.lowest && chunk[top]?.blocks?.isEmpty != false) top--
        if (top < chunk.sections.lowest) top = Int.MIN_VALUE
        val bottom = if (airOccupies) chunk.world.dimension.minSection else chunk.sections.lowest
        for (sectionHeight in top downTo bottom) {
            val blocks = chunk[sectionHeight]?.blocks?.takeUnless { it.isEmpty }
            if (blocks == null && !airOccupies) continue
            for (y in SECTION_MAX_Y downTo 0) {
                if (!occupied(type, blocks?.get(InSectionPosition(x, y, z)), air, tag)) continue
                map[(z shl 4) or x] = sectionHeight * 16 + y - minY + 1
                return
            }
        }
        if (!keepEmpty) {
            map[(z shl 4) or x] = 0
        }
    }

    /** Surface maps skip every air block; the motion maps test the block's tags, canonical air ([air]) for a missing state. */
    private fun occupied(type: Int, state: BlockState?, air: Block?, tag: Tag<RegistryItem>?): Boolean {
        if (type == 0 || type == 1) return !state.isAir()
        val block = state?.block ?: air ?: return false
        return when (type) {
            2, 3 -> tag != null && block in tag
            4, 5 -> (tag != null && block in tag) || state.hasFluid()
            else -> false
        }
    }

    private fun tag(tag: ResourceLocation): Tag<RegistryItem>? = chunk.world.session.tags?.get(MinecraftTagTypes.BLOCK)?.get(tag)

    private fun BlockState?.hasFluid() = this != null && BlockStateFlags.FLUID in flags

    companion object {
        const val TYPES = 6
        val TRACKED = intArrayOf(1, 3, 4, 5)
        private val AIR = minecraft("air")
        val TAG_MOTION = ResourceLocation("minecraft", "blocks_motion_in_heightmap")
        val TAG_MOTION_NO_LEAVES = ResourceLocation("minecraft", "blocks_motion_in_heightmap_no_leaves")

        fun bits(height: Int): Int = Int.SIZE_BITS - height.countLeadingZeroBits()
        fun valueCount(bits: Int): Int = Long.SIZE_BITS / bits
        fun longCount(height: Int): Int = (SECTION_WIDTH_X * SECTION_WIDTH_Z + valueCount(bits(height)) - 1) / valueCount(bits(height))
    }
}
