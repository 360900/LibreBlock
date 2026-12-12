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

package org.libreblock.gui.rendering.chunk.queue.loading

import de.bixilon.kutil.concurrent.lock.Lock
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.profiler.stack.StackedProfiler.Companion.invoke
import de.bixilon.kutil.time.TimeUtil.now
import de.bixilon.kutil.unit.Bytes.Companion.bytes
import de.bixilon.kutil.unit.Bytes.Companion.gigabytes
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.chunk.ChunkRenderer
import org.libreblock.gui.rendering.chunk.mesh.ChunkMeshes
import org.libreblock.gui.rendering.chunk.util.ChunkRendererUtil.maxBusyTime

class MeshLoadingQueue(
    private val renderer: ChunkRenderer,
) {
    private val comparator = LoadingQueueComparator()
    private val meshes = ArrayDeque<ChunkMeshes>(100)
    private val positions: MutableSet<SectionPosition> = HashSet()
    private val lock = Lock.lock()
    private var closed = false


    val max = if (Runtime.getRuntime().maxMemory().bytes > 1.gigabytes) 120 else 60
    val size get() = meshes.size


    var updates = 0
        get() {
            val value = field
            field = 0
            return value
        }



    fun sort() = lock.locked {
        comparator.update(renderer.sections.cameraBlock)
        meshes.sortWith(comparator)
    }

    fun work() {
        if (meshes.isEmpty()) return
        val start = now()
        val maxTime = renderer.maxBusyTime

        var index = 0
        lock.locked {
            while (meshes.isNotEmpty()) {
                if (++index % BATCH_SIZE == 0 && now() - start >= maxTime) break

                val mesh = this.meshes.removeFirst()
                this.positions -= mesh.position

                renderer.context.profiler("load$index") { mesh.load() }

                updates++
                renderer.loaded += mesh
            }
        }
    }


    operator fun plusAssign(mesh: ChunkMeshes) = lock.locked {
        if (closed) return@locked mesh.drop()
        this.meshes += mesh
        sort()

        this.positions += mesh.position
    }


    fun removeIf(predicate: (position: SectionPosition) -> Boolean) = lock.locked {
        val iterator = meshes.iterator()
        while (iterator.hasNext()) {
            val mesh = iterator.next()
            if (!predicate.invoke(mesh.position)) continue

            iterator.remove()
            this.positions -= mesh.position

            mesh.drop()
            renderer.cache -= mesh.position
        }
    }

    operator fun minusAssign(position: ChunkPosition) = removeIf { it.chunkPosition == position }

    operator fun minusAssign(position: SectionPosition) = lock.locked {
        if (!this.positions.remove(position)) return@locked

        val iterator = meshes.iterator()
        while (iterator.hasNext()) {
            val mesh = iterator.next()
            if (mesh.position != position) continue

            iterator.remove()

            mesh.drop()
            renderer.cache -= mesh.position
            break
        }
    }

    fun clear() = lock.locked {
        for (mesh in meshes) {
            mesh.drop()
            renderer.cache -= mesh.position
        }
        meshes.clear()
        positions.clear()
    }

    /** Meshes queued from now on are dropped. */
    fun close() = lock.locked {
        closed = true
        clear()
    }

    companion object {
        const val BATCH_SIZE = 5
    }
}
