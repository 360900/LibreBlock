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

package org.libreblock.data.world.container.entity

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.concurrent.lock.Lock
import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.Tickable
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.BlockEntityTypes
import org.libreblock.data.registries.blocks.entites.BlockEntityType
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.blocks.types.entity.BlockWithEntity
import org.libreblock.data.world.chunk.ChunkSection
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.container.SectionDataProvider
import org.libreblock.data.world.container.palette.ArraySectionStorage
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.InSectionPosition
import java.util.stream.IntStream

class BlockEntityDataProvider(
    lock: Lock? = null,
    val section: ChunkSection,
) : SectionDataProvider<BlockEntity>(lock, true), Tickable {

    override fun create() = ArraySectionStorage(arrayOfNulls<BlockEntity?>(ChunkSize.BLOCKS_PER_SECTION))

    private fun create(position: InSectionPosition, state: BlockState, allowMovingPiston: Boolean = false): BlockEntity? {
        if (!allowMovingPiston && state.block.identifier == minecraft("moving_piston")) return null
        val session = section.chunk.world.session
        val blockPosition = BlockPosition.of(section.chunk.position, section.height, position)
        var entity = BlockEntityTypes.build(session, blockPosition, state)
        if (entity == null) {
            if (state.block !is BlockWithEntity<*>) return null
            val block = state.block.unsafeCast<BlockWithEntity<*>>()
            entity = block.createBlockEntity(session, blockPosition, state) ?: return null
        }
        if (!entity.typed) {
            runCatching {
                session.registries.blockEntityType[BlockEntityTypes.typeOf(state.block.identifier)?.identifier]?.let { entity.type = it }
            }
        }
        this[position] = entity
        entity.onAddedToLevel()
        return entity
    }

    private fun getOrCreate(position: InSectionPosition): BlockEntity? {
        this[position]?.let { return it }
        val state = section.blocks[position] ?: return null
        return create(position, state)
    }

    /** Piston moves create their moving piston entity directly (block/entities, Piston). */
    fun createMovingPiston(position: InSectionPosition): BlockEntity? {
        this[position]?.let { return it }
        val state = section.blocks[position] ?: return null
        return create(position, state, allowMovingPiston = true)
    }

    fun update(position: InSectionPosition): BlockEntity? {
        val state = section.blocks[position] ?: return this[position]
        this[position]?.let { entity ->
            if (entity.accepts(state)) {
                entity.update(state)
                return entity
            }
            this[position] = null
            entity.onRemoved()
        }
        return getOrCreate(position)?.also { it.update(state) }
    }

    /** A chunk payload entry: the chunk's own lookup, then load only when the sent type matches. */
    fun load(position: InSectionPosition, type: BlockEntityType<*>?, nbt: JsonObject?) {
        val entity = getOrCreate(position) ?: return
        entity.update(section.blocks[position] ?: return)
        if (nbt == null || type == null) return
        if (entity.typeOrNull()?.identifier != type.identifier) return
        entity.load(nbt)
    }

    override fun beforeClear(): (() -> Unit)? {
        val data = data ?: return null
        val removed = ArrayList<BlockEntity>()
        for (index in 0 until ChunkSize.BLOCKS_PER_SECTION) data[index]?.let(removed::add)
        if (removed.isEmpty()) return null
        return { for (entity in removed) entity.onRemoved() }
    }

    /** A copy of [source] as it is now */
    fun copy(source: BlockEntityDataProvider) = copyData(source)

    private val occupiedLock = Any()
    private var changes = 0
    @Volatile
    private var occupied: IntArray? = null

    override fun entriesChanged() = synchronized(occupiedLock) {
        changes++
        occupied = null
    }

    /** The indices that hold an entity, ascending; kept until an entry changes, so a tick does not walk the whole section */
    private fun occupied(): IntArray {
        occupied?.let { return it }
        val before = synchronized(occupiedLock) { changes }
        val data = data
        val indices = if (data == null) IntArray(0) else IntStream.range(0, ChunkSize.BLOCKS_PER_SECTION).filter { data[it] != null }.toArray()
        synchronized(occupiedLock) { if (changes == before) occupied = indices }
        return indices
    }

    fun collect(target: MutableList<BlockEntity>) {
        if (isEmpty) return
        for (index in occupied()) target += this[InSectionPosition(index)] ?: continue
    }

    override fun tick() {
        if (isEmpty) return
        var indices = occupied()
        var next = 0
        while (next < indices.size) {
            val index = indices[next++]
            section.chunk.world.chunks.ticker.tick(this[InSectionPosition(index)] ?: continue)
            val current = occupied()
            if (current === indices) continue
            // the tick changed the section: go on behind this entry
            indices = current
            next = current.binarySearch(index + 1).let { if (it < 0) -it - 1 else it }
        }
    }
}
