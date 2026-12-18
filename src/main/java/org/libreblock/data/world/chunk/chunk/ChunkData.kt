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

package org.libreblock.data.world.chunk.chunk

import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.world.biome.source.BiomeSource
import org.libreblock.data.world.biome.source.PalettedBiomeArray
import org.libreblock.data.world.chunk.ChunkSection
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.positions.InChunkPosition
import it.unimi.dsi.fastutil.ints.Int2ObjectMap
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap

class ChunkData(
    var blocks: Array<Array<BlockState?>?>? = null,
    var entities: Int2ObjectOpenHashMap<JsonObject>? = null,
    var biomeSource: BiomeSource? = null,
    var sections: Array<ChunkSectionData>? = null,
    var blockEntities: List<BlockEntityData>? = null,
    var heightmaps: Map<Int, IntArray?>? = null,
    var partial: ChunkSectionData? = null,
) {

    @Deprecated("useless")
    fun update(data: ChunkData) {
        data.blocks?.let { this.blocks = it }
        data.entities?.let { this.entities = it }
        data.biomeSource?.let { this.biomeSource = it }
        data.sections?.let { this.sections = it }
        data.blockEntities?.let { this.blockEntities = it }
        data.heightmaps?.let { this.heightmaps = it }
    }


    /** The light engine reads block states and source heights while it runs: a chunk's blocks are replaced between two runs (light/engine 2.1, 7.3). */
    private inline fun Chunk.betweenLightRuns(replace: () -> Unit) = lock.locked { synchronized(world.light) { replace() } }

    private fun Chunk.update(blocks: Array<Array<BlockState?>?>, replace: Boolean, affected: MutableSet<ChunkSection>?) {
        val removals = ArrayList<() -> Unit>()
        betweenLightRuns {
            val minSection = world.dimension.minSection
            for ((index, data) in blocks.withIndex()) {
                val height = index + minSection
                var section = this.sections[height]

                if (data == null) {
                    if (replace && section != null) {
                        section.clear(removals)
                        affected?.add(section)
                    }
                    continue
                }

                if (section == null) {
                    section = this.sections.create(height) ?: continue
                }
                section.blocks.clear()
                section.entities.clear(removals)

                section.blocks.setData(data)

                affected?.add(section)
            }

            this.light.sources.recalculate()
        }
        removals.forEach { it.invoke() }
    }

    /** Each section's blocks, then its biomes, in order: a biome lookup error or the read error of a [partial] section stops there. */
    private fun Chunk.updateSections(sections: Array<ChunkSectionData>, partial: ChunkSectionData?, affected: MutableSet<ChunkSection>?) {
        val removals = ArrayList<() -> Unit>()
        var error: Exception? = null
        betweenLightRuns {
            val minSection = world.dimension.minSection
            val biomes = this.biomeSource as? PalettedBiomeArray ?: PalettedBiomeArray(arrayOfNulls(world.dimension.sections), minSection, 4).also { this.biomeSource = it }
            for (index in 0 until sections.size + if (partial != null) 1 else 0) {
                val data = sections.getOrNull(index) ?: partial!!
                val height = index + minSection
                val section = this.sections[height] ?: this.sections.create(height)
                if (section != null) {
                    section.blocks.clear()
                    section.entities.clear(removals)

                    data.blocks?.let { section.blocks.setData(it) } ?: section.blocks.setEmpty()
                    section.blocks.overrideCounts(data.nonAirCount, data.fluidCount, data.invalid)

                    affected?.add(section)
                }
                try {
                    biomes.seed(index)
                } catch (exception: Exception) {
                    error = exception
                    break
                }
                if (data === partial) break
                biomes.set(index, data.biomes)
                section?.biomes?.clear()
            }

            this.light.sources.recalculate()
        }
        removals.forEach { it.invoke() }
        error?.let { throw it }
    }

    private fun Chunk.updateBiomes(source: BiomeSource?, affected: MutableSet<ChunkSection>?) {
        source?.let {
            this.biomeSource = it
            this.sections.forEach { section ->
                if (section.biomes.isEmpty) return@forEach
                section.biomes.clear()
                affected?.add(section)
            }
        }
    }

    private fun Chunk.update(data: Int2ObjectMap<JsonObject>?, affected: MutableSet<ChunkSection>?) {
        sections.forEach { section ->
            if (data == null && affected != null && section !in affected) return@forEach
            val blocks = section.blocks
            if (blocks.entityCount == 0) return@forEach
            val yOffset = section.height * ChunkSize.SECTION_HEIGHT_Y

            blocks.forEach { position, state -> // TODO: break if reached entity counter
                if (BlockStateFlags.ENTITY !in state.flags) return@forEach

                val entity = section.entities.update(position) ?: return@forEach
                val inChunk = InChunkPosition(position.x, position.y + yOffset, position.z)
                data?.get(inChunk.raw)?.let { entity.updateNBT(it) }

                affected?.add(section)
            }
        }
    }

    private fun Chunk.updateBlockEntities(data: List<BlockEntityData>, affected: MutableSet<ChunkSection>?) {
        for (entry in data) {
            val position = entry.position
            val section = this.sections[position.sectionHeight] ?: continue
            section.entities.load(position.inSectionPosition, entry.type, entry.nbt)
            affected?.add(section)
        }
    }

    private fun Chunk.update(replace: Boolean, affected: MutableSet<ChunkSection>?) {
        val blocks = this@ChunkData.blocks
        val entities = this@ChunkData.entities

        this@ChunkData.sections?.let { updateSections(it, partial, affected) } ?: blocks?.let { update(it, replace, affected) }
        updateBiomes(this@ChunkData.biomeSource, affected)

        this@ChunkData.heightmaps?.let { heightmaps.apply(it) }

        if (blockEntities != null) {
            updateBlockEntities(blockEntities!!, affected)
        } else if (blocks != null || entities != null) { // this operation is expensive, only do it if data has changed
            update(entities, affected)
        }
    }


    fun update(chunk: Chunk, replace: Boolean): Set<ChunkSection> {
        val affected: MutableSet<ChunkSection> = HashSet(5)

        chunk.update(replace, affected)

        return affected
    }
}
