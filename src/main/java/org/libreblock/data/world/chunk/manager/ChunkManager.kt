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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

/** Its monitor serializes block, block entity and column mutations; take it before world, chunk and light locks. */
class ChunkManager(
    val world: World,
    chunkCapacity: Int = 0,
) {
    val chunks: LockMap<ChunkPosition, Chunk> = LockMap(ConcurrentHashMap(chunkCapacity), world.lock)
    private val ticking = ConcurrentHashMap.newKeySet<ChunkPosition>()
    private val tickingChanges = AtomicInteger()
    @Volatile private var tickingView = TickingView(-1, emptySet())
    val size = WorldSizeManager(world)
    val ticker = ChunkTicker(this)
    var revision by observed(0)

    private val recordLock = Any()
    private var generation = 0
    private var loadingRecord = ChunkLoadingRecord()

    /** `null` until a server view distance arrives, then chunks are kept in fixed slots around [center]. */
    @Volatile private var storage: Storage? = null
    private var distance: Int? = null
    val radius get() = storage?.radius ?: Int.MAX_VALUE
    val capacity get() = storage?.slots?.size ?: 0

    /** Storage slots holding a chunk, stale ones outside the window included (other/gaps-11 statement 20). */
    val held get() = storage?.slots?.count { it != null } ?: chunks.unsafe.size

    val tickingCount get() = ticking.size

    @Volatile var center = ChunkPosition.EMPTY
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
        val storage = this.storage ?: return chunks.unsafe[position] // never the world lock: the light engine looks chunks up while it runs
        if (!storage.inWindow(position, center)) return null
        return storage[position]?.takeIf { it.position == position }
    }

    operator fun get(x: Int, z: Int) = this[ChunkPosition(x, z)]

    /** A chunk kept in storage, even when it is outside the current window and therefore not loaded. */
    fun stored(position: ChunkPosition): Chunk? = chunks[position]

    fun enableTicking(position: ChunkPosition) {
        ticking += position
        tickingChanges.incrementAndGet()
    }

    private fun disableTicking(position: ChunkPosition) {
        ticking -= position
        tickingChanges.incrementAndGet()
    }

    fun isTicking(position: ChunkPosition) = position in ticking

    /** The ticking chunks as they are now; later loads and unloads leave it alone, so one entity traversal decides with the same chunks for roots and riders. */
    fun tickingSnapshot(): Set<ChunkPosition> {
        val changes = tickingChanges.get()
        val view = tickingView
        if (view.changes == changes) return view.positions
        // A change made while copying bumps the counter again, so this copy is not reused after it.
        return HashSet(ticking).also { tickingView = TickingView(changes, it) }
    }

    fun isInWindow(position: ChunkPosition) = storage?.inWindow(position, center) ?: true

    fun setCenter(center: ChunkPosition) = synchronized(world.light) { this.center = center } // the window moves between two light engine runs

    /** d is the server view distance; r = max(2, d) + 3. */
    fun setRadius(distance: Int) {
        val radius = maxOf(2, distance) + 3
        this.distance = distance
        val previous = this.storage
        if (radius == previous?.radius) return

        val next = Storage(radius)
        val nextRecord = ChunkLoadingRecord(generation)
        val held = previous?.slots?.filterNotNull() ?: chunks.unsafe.values
        for (chunk in held) {
            if (!next.inWindow(chunk.position, center)) continue
            next[chunk.position] = chunk
            nextRecord.onColumnAdded(chunk.position)
            nextRecord.recordSections(chunk)
        }
        synchronized(world.light) { this.storage = next } // the storage is replaced between two light engine runs
        synchronized(recordLock) { loadingRecord = nextRecord }
        revision++
    }

    @Synchronized
    fun unload(position: ChunkPosition) {
        if (get(position) == null) {
            if (stored(position) == null) disableTicking(position)
            return
        }
        remove(position)
    }

    /** Removes a stored chunk without the loaded check, for replacing a slot or a loaded chunk. */
    private fun remove(position: ChunkPosition) {
        val chunk = world.lock.locked {
            val chunk = synchronized(world.light) { // a chunk leaves between two light engine runs, with its light switched off
                val chunk = chunks.unsafe.remove(position) ?: return
                storage?.let { if (it[position] === chunk) it[position] = null }
                disableTicking(position)
                chunk.light.enabled = false
                chunk
            }
            chunk.sections.forEach { it.entities.clear() }
            size.onUnload(position)
            return@locked chunk
        }
        synchronized(recordLock) {
            loadingRecord.onColumnRemoved(position)
            loadingRecord.recordAllSectionsEmpty(position, world.dimension.minSection, world.dimension.sections)
        }
        val updates = hashSetOf<AbstractWorldUpdate>(ChunkUnloadUpdate(chunk))
        unlinkNeighbours(chunk, updates)
        for (update in updates) {
            world.session.events.fire(WorldUpdateEvent(world.session, update))
        }
        revision++
    }

    private fun unlinkNeighbours(chunk: Chunk, updates: MutableSet<AbstractWorldUpdate>) {
        val neighbours = chunk.neighbours
        for ((index, neighbour) in neighbours.array.withIndex()) {
            if (neighbour == null) continue
            val offset = ChunkPosition(ChunkNeighbourUtil.OFFSETS[index])
            neighbour.neighbours.remove(-offset)
            updates += NeighbourSetUpdate(neighbour)
            neighbours.array[index] = null
        }
    }

    /** Drops a stored column that holds no slot without an unload step; renderers still forget its block entities. */
    private fun discard(position: ChunkPosition): Chunk? {
        val chunk = world.lock.locked {
            synchronized(world.light) {
                val chunk = chunks.unsafe.remove(position) ?: return@locked null
                storage?.let { if (it[position] === chunk) it[position] = null }
                chunk
            }
        } ?: return null
        synchronized(recordLock) {
            loadingRecord.onColumnRemoved(position)
            loadingRecord.recordAllSectionsEmpty(position, world.dimension.minSection, world.dimension.sections)
        }
        val updates = hashSetOf<AbstractWorldUpdate>(ChunkUnloadUpdate(chunk))
        unlinkNeighbours(chunk, updates)
        for (update in updates) {
            world.session.events.fire(WorldUpdateEvent(world.session, update))
        }
        return chunk
    }

    operator fun minusAssign(position: ChunkPosition) = unload(position)

    @Synchronized
    fun clear() {
        world.lock.locked {
            chunks.unsafe.clear()
            ticking.clear()
            tickingChanges.incrementAndGet()
            center = ChunkPosition.EMPTY
            storage = storage?.let { Storage(it.radius) }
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

    @Synchronized
    fun update(position: ChunkPosition, data: ChunkData, replace: Boolean): Chunk {
        var created = false
        var occupant: Chunk? = null
        var discarded: Chunk? = null
        val chunk = world.lock.locked {
            val storage = this.storage
            if (storage == null) {
                return@locked chunks.unsafe[position]
            }
            val candidate = storage[position]
            if (candidate?.position == position) return@locked candidate
            occupant = candidate
            null
        } ?: run {
            occupant?.let { remove(it.position) }
            discarded = discard(position)
            created = true
            world.lock.locked {
                val created = create(position)
                storage?.set(position, created)
                created
            }
        }

        val affected = data.update(chunk, replace && !created)
        enableTicking(position)

        synchronized(recordLock) {
            if (created) loadingRecord.onColumnAdded(chunk.position)
            loadingRecord.recordSections(chunk)
        }

        size.onCreate(chunk.position)
        world.view.updateServerDistance()

        revision++
        discarded?.let { old ->
            for (entity in world.entities.snapshot()) {
                entity.rebaseChunk(old, chunk)
            }
        }
        if (created || data.sections != null || data.blocks != null) chunk.loaded = revision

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


    fun tick() {
        ticker.tick()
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

    private class TickingView(val changes: Int, val positions: Set<ChunkPosition>)

    /** The slots of one storage radius (protocol/chunk-format 8.2); radius and slots are replaced together, lookups run on other threads. */
    private class Storage(val radius: Int) {
        private val width = 2 * radius + 1
        val slots = arrayOfNulls<Chunk>(width * width)

        private fun slot(position: ChunkPosition) = floorMod(position.z, width) * width + floorMod(position.x, width)

        fun inWindow(position: ChunkPosition, center: ChunkPosition) = abs(position.x - center.x) <= radius && abs(position.z - center.z) <= radius

        operator fun get(position: ChunkPosition) = slots[slot(position)]

        operator fun set(position: ChunkPosition, chunk: Chunk?) {
            slots[slot(position)] = chunk
        }
    }
}
