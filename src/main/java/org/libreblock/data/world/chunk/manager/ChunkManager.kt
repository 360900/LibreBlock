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

package org.libreblock.data.world.chunk.manager

import de.bixilon.kutil.collections.map.LockMap
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import org.libreblock.data.world.World
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.chunk.chunk.ChunkData
import org.libreblock.data.world.chunk.manager.size.WorldSizeManager
import org.libreblock.data.world.chunk.neighbours.ChunkNeighbourUtil
import org.libreblock.data.world.chunk.update.AbstractWorldUpdate
import org.libreblock.data.world.chunk.update.WorldUpdateEvent
import org.libreblock.data.world.chunk.update.SectionMarkEvent
import org.libreblock.data.world.chunk.update.chunk.ChunkDataUpdate
import org.libreblock.data.world.chunk.update.chunk.ChunkUnloadUpdate
import org.libreblock.data.world.chunk.update.chunk.NeighbourSetUpdate
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.SectionPosition
import java.lang.Math.floorMod
import kotlin.math.abs

class ChunkManager(
    val world: World,
    chunkCapacity: Int = 0,
) {
    val chunks: LockMap<ChunkPosition, Chunk> = LockMap(HashMap(chunkCapacity), world.lock)
    val size = WorldSizeManager(world)
    val ticker = ChunkTicker(this)
    var revision by observed(0)

    private val recordLock = Any()
    private var generation = 0
    private var loadingRecord = ChunkLoadingRecord()

    /** `null` until a server view distance arrives, then chunks are kept in fixed slots around [center]. */
    private var slots: Array<Chunk?>? = null
    private var distance: Int? = null
    var radius = Int.MAX_VALUE
        private set
    var center = ChunkPosition.EMPTY
        private set

    /** Hands over the current loading record and starts a fresh empty record. */
    fun takeLoadingRecord(): ChunkLoadingRecord = synchronized(recordLock) {
        val current = loadingRecord
        loadingRecord = ChunkLoadingRecord(generation)
        current
    }

    fun recordSectionEmptiness(chunk: Chunk, sectionHeight: Int, empty: Boolean) {
        if (this[chunk.position] !== chunk) return
        synchronized(recordLock) {
            loadingRecord.onSectionEmptiness(SectionPosition.of(chunk.position, sectionHeight), empty)
        }
    }


    operator fun get(position: ChunkPosition): Chunk? {
        val slots = this.slots ?: return chunks[position]
        if (!isInWindow(position)) return null
        return slots[slot(position)]?.takeIf { it.position == position }
    }

    operator fun get(x: Int, z: Int) = this[ChunkPosition(x, z)]

    /** A chunk kept in storage, even when it is outside the current window and therefore not loaded. */
    fun stored(position: ChunkPosition): Chunk? = chunks[position]

    fun isInWindow(position: ChunkPosition): Boolean {
        if (slots == null) return true
        return abs(position.x - center.x) <= radius && abs(position.z - center.z) <= radius
    }

    private fun slot(position: ChunkPosition): Int {
        val width = 2 * radius + 1
        return floorMod(position.z, width) * width + floorMod(position.x, width)
    }

    fun setCenter(center: ChunkPosition) {
        this.center = center
    }

    /** d is the server view distance; r = max(2, d) + 3. */
    fun setRadius(distance: Int) {
        val radius = maxOf(2, distance) + 3
        this.distance = distance
        if (radius == this.radius && slots != null) return
        this.radius = radius

        val width = 2 * radius + 1
        val next = arrayOfNulls<Chunk>(width * width)
        val previous = this.slots
        this.slots = next
        val nextRecord = ChunkLoadingRecord(generation)
        val held = previous?.filterNotNull() ?: chunks.unsafe.values
        for (chunk in held) {
            if (!isInWindow(chunk.position)) continue
            next[slot(chunk.position)] = chunk
            nextRecord.onColumnAdded(chunk.position)
            nextRecord.recordSections(chunk)
        }
        synchronized(recordLock) { loadingRecord = nextRecord }
        revision++
    }

    fun unload(position: ChunkPosition) {
        if (get(position) == null) return
        remove(position)
    }

    /** Removes a stored chunk without the loaded check, for replacing a slot or a loaded chunk. */
    private fun remove(position: ChunkPosition) {
        val chunk = world.lock.locked {
            val chunk = chunks.unsafe.remove(position) ?: return
            slots?.let { slots ->
                val slot = slot(position)
                if (slots[slot] === chunk) slots[slot] = null
            }
            chunk.sections.forEach { it.entities.clear() }
            chunk.light.enabled = false
            size.onUnload(position)
            return@locked chunk
        }
        synchronized(recordLock) {
            loadingRecord.onColumnRemoved(position)
            loadingRecord.recordAllSectionsEmpty(position, world.dimension.minSection, world.dimension.sections)
        }
        val updates = hashSetOf<AbstractWorldUpdate>(ChunkUnloadUpdate(chunk))

        val neighbours = chunk.neighbours
        for ((index, neighbour) in neighbours.array.withIndex()) {
            if (neighbour == null) continue
            val offset = ChunkPosition(ChunkNeighbourUtil.OFFSETS[index])
            neighbour.neighbours.remove(-offset)
            updates += NeighbourSetUpdate(neighbour)
            neighbours.array[index] = null
        }
        world.occlusion++

        for (update in updates) {
            world.session.events.fire(WorldUpdateEvent(world.session, update))
        }
        revision++
    }

    operator fun minusAssign(position: ChunkPosition) = unload(position)

    fun clear() {
        world.lock.locked {
            chunks.unsafe.clear()
            center = ChunkPosition.EMPTY
            val width = 2 * radius + 1
            slots = if (distance == null) null else arrayOfNulls(width * width)
        }
        synchronized(recordLock) { loadingRecord = ChunkLoadingRecord(++generation) }
        size.clear()
        world.view.updateServerDistance()
        revision++
    }

    private fun create(position: ChunkPosition): Chunk {
        val chunk = Chunk(world, position)

        for (index in 0 until ChunkNeighbourUtil.COUNT) {
            if (chunk.neighbours.array[index] != null) continue
            val offset = ChunkPosition(ChunkNeighbourUtil.OFFSETS[index])
            val neighbour = this.chunks.unsafe[chunk.position + offset] ?: continue
            chunk.neighbours[offset] = neighbour
            neighbour.neighbours[-offset] = chunk
        }

        this.chunks.unsafe[position] = chunk

        return chunk
    }

    fun update(position: ChunkPosition, data: ChunkData, replace: Boolean): Chunk {
        var created = false
        var occupant: Chunk? = null
        val chunk = world.lock.locked {
            val slots = this.slots
            if (slots == null) {
                return@locked chunks.unsafe[position]
            }
            val candidate = slots[slot(position)]
            if (candidate?.position == position) return@locked candidate
            occupant = candidate
            null
        } ?: run {
            occupant?.let { remove(it.position) }
            world.lock.locked { chunks.unsafe[position] }?.let { remove(it.position) }
            created = true
            world.lock.locked {
                val created = create(position)
                slots?.let { slots -> slots[slot(position)] = created }
                created
            }
        }

        val affected = data.update(chunk, replace && !created)

        synchronized(recordLock) {
            if (created) loadingRecord.onColumnAdded(chunk.position)
            loadingRecord.recordSections(chunk)
        }

        size.onCreate(chunk.position)
        world.view.updateServerDistance()

        revision++

        if (affected.isNotEmpty()) {
            ChunkDataUpdate(chunk, affected).fire(world.session)
        }

        if (created) {
            if (chunk.neighbours.complete) NeighbourSetUpdate(chunk).fire(world.session)
            for (neighbour in chunk.neighbours.array) {
                if (neighbour == null) continue
                NeighbourSetUpdate(neighbour).fire(world.session)
            }
        }


        return chunk
    }

    operator fun set(position: ChunkPosition, data: ChunkData) = update(position, data, true)


    fun tick(simulationDistance: Int, cameraPosition: ChunkPosition) {
        ticker.tick(simulationDistance, cameraPosition)
    }

    /** Re-render marks for every layer of [position]'s column and of its eight neighbours, loaded or not (world/client-chunks 6.2). */
    fun markForRender(position: ChunkPosition) {
        val dimension = world.dimension
        val sections = ArrayList<SectionPosition>(9 * dimension.sections)
        for (x in -1..1) for (z in -1..1) for (y in dimension.minSection..dimension.maxSection) sections += SectionPosition(position.x + x, y, position.z + z)
        world.session.events.fire(SectionMarkEvent(world.session, sections))
    }

    inline fun forEach(consumer: (Chunk) -> Unit) {
        for ((_, chunk) in this.chunks.unsafe) {
            consumer.invoke(chunk)
        }
    }
}
