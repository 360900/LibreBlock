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
package org.libreblock.data.world.chunk.chunk

import de.bixilon.kutil.cast.CastUtil.unsafeNull
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.concurrent.lock.locks.reentrant.ReentrantRWLock
import org.libreblock.data.Tickable
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.BlockEntityTypes
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.isAir
import org.libreblock.data.registries.blocks.state.normalizeAir
import org.libreblock.data.world.World
import org.libreblock.data.world.biome.source.BiomeSource
import org.libreblock.data.world.chunk.ChunkSection
import org.libreblock.data.world.chunk.heightmap.ChunkHeightmaps
import org.libreblock.data.world.chunk.light.section.ChunkLight
import org.libreblock.data.world.chunk.neighbours.ChunkNeighbours
import org.libreblock.data.world.chunk.update.block.ChunkLocalBlockUpdate
import org.libreblock.data.world.chunk.update.block.ProposedBlockChange
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.InChunkPosition
import org.libreblock.data.world.positions.SectionHeight

/**
 * Collection of chunk sections (height aligned)
 */
class Chunk(
    val world: World,
    val position: ChunkPosition,
) : Tickable {
    val lock = ReentrantRWLock()
    val light = ChunkLight(this)
    val heightmaps = ChunkHeightmaps(this)
    val sections = ChunkSectionManagement(this)
    var biomeSource: BiomeSource? = null
    /** The manager revision that last loaded this column's blocks. */
    internal var loaded = 0

    val neighbours = ChunkNeighbours(this)

    operator fun get(sectionHeight: SectionHeight): ChunkSection? = sections[sectionHeight]

    operator fun get(position: InChunkPosition): BlockState? {
        return this[position.sectionHeight]?.blocks?.get(position.inSectionPosition)
    }

    operator fun set(position: InChunkPosition, state: BlockState?) {
        setBlock(position, state, false)
    }

    fun setBlock(position: InChunkPosition, state: BlockState?, playerCaused: Boolean = false): Boolean {
        val normalized = state.normalizeAir()
        val existing = this[position.sectionHeight]
        if (normalized.isAir() && (existing == null || existing.blocks.isEmpty)) return false
        val section = existing ?: sections.create(position.sectionHeight) ?: return false
        return section.setBlock(position.inSectionPosition, normalized, playerCaused)
    }

    fun getBlockEntity(position: InChunkPosition): BlockEntity? {
        return this[position.sectionHeight]?.entities?.get(position.inSectionPosition)
    }

    fun updateBlockEntity(position: InChunkPosition): BlockEntity? {
        return this[position.sectionHeight]?.entities?.update(position.inSectionPosition)
    }

    fun apply(update: ProposedBlockChange) {
        if (update.unknown) {
            if (update.position.sectionHeight in world.dimension.minSection..world.dimension.maxSection) {
                throw NullPointerException("Unknown block state at ${update.position}")
            }
            return
        }
        this[update.position] = update.state
    }

    private fun unsafeApply(vararg updates: ProposedBlockChange): Set<ChunkLocalBlockUpdate.Change> {
        val executed: MutableSet<ChunkLocalBlockUpdate.Change> = HashSet(updates.size)

        for (update in updates) {
            val position = update.position
            val state = update.state.normalizeAir()
            val sectionHeight = position.sectionHeight

            if (update.unknown) {
                if (sectionHeight in world.dimension.minSection..world.dimension.maxSection) {
                    throw NullPointerException("Unknown block state at $position")
                }
                continue
            }

            var section = this[sectionHeight]
            if (state.isAir() && (section == null || section.blocks.isEmpty)) continue

            section = this.sections.create(sectionHeight) ?: continue
            val empty = section.blocks.isEmpty
            val previous = section.blocks.set(position.inSectionPosition, state)

            if (previous == state) continue
            val isEmpty = section.blocks.isEmpty
            light.onBlockChange(position, empty, isEmpty, previous, state)
            if (empty != isEmpty) world.chunks?.recordSectionEmptiness(this, sectionHeight, isEmpty)
            if (previous?.block != state?.block) {
                val keep = previous != null && state != null && BlockEntityTypes.keepsEntity(world.session.tags, previous, state)
                if (!keep) {
                    section.entities[position.inSectionPosition]?.onRemoved()
                    section.entities[position.inSectionPosition] = null
                }
            }

            section.entities.update(position.inSectionPosition)
            heightmaps.onBlockChange(position)

            executed += ChunkLocalBlockUpdate.Change(update.position, previous, state)
        }

        return executed
    }

    fun apply(vararg updates: ProposedBlockChange) {
        if (updates.isEmpty()) return
        if (updates.size == 1) return apply(updates.first())


        var executed: Set<ChunkLocalBlockUpdate.Change> = unsafeNull()
        lock.locked {
            executed = synchronized(world.light) { unsafeApply(*updates) }

            if (executed.isEmpty()) return
        }

        ChunkLocalBlockUpdate(this, executed).fire(world.session)
    }

    @Deprecated("sections.create")
    fun getOrPut(height: Int) = sections.create(height)

    val hasBlockEntities: Boolean
        get() {
            sections.forEach { if (!it.entities.isEmpty) return true }
            return false
        }

    override fun tick() {
        sections.forEach { it.tick() }
    }

    override fun toString() = "Chunk($position)"
}


