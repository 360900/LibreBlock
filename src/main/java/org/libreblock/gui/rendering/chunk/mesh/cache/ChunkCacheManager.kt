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

package org.libreblock.gui.rendering.chunk.mesh.cache

import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.concurrent.lock.locks.reentrant.ReentrantLock
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.chunk.ChunkRenderer
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap

class ChunkCacheManager(
    val renderer: ChunkRenderer,
) {
    private val caches: HashMap<ChunkPosition, Int2ObjectOpenHashMap<ChunkMeshCache>> = HashMap(100)
    private val lock = ReentrantLock()
    private var closed = false
    val references = BlockEntityReferences(renderer.context)

    fun clear() = lock.locked {
        for (sections in caches.values) {
            sections.values.forEach(ChunkMeshCache::unload)
        }
        this.caches.clear()
    }

    /** Caches stored from now on are unloaded at once. */
    fun close() = lock.locked {
        closed = true
        clear()
    }

    operator fun set(position: SectionPosition, cache: ChunkMeshCache) = lock.locked {
        if (closed) return@locked cache.unload()
        this.caches.getOrPut(position.chunkPosition) { Int2ObjectOpenHashMap() }.put(position.y, cache)?.unload()
    }

    private fun remove(position: SectionPosition): ChunkMeshCache? = lock.locked {
        val sections = this.caches[position.chunkPosition] ?: return@locked null
        val cache = sections.remove(position.y) ?: return@locked null

        if (sections.isEmpty()) {
            this.caches -= position.chunkPosition
        }

        return@locked cache
    }

    operator fun get(position: SectionPosition) = remove(position)

    operator fun minusAssign(position: SectionPosition) {
        remove(position)?.unload()
    }

    operator fun minusAssign(position: ChunkPosition) {
        val sections = lock.locked { caches.remove(position) } ?: return

        sections.values.forEach(ChunkMeshCache::unload)
    }
}
