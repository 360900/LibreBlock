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
import de.bixilon.kutil.time.TimeUtil.now
import org.libreblock.gui.rendering.chunk.ChunkRenderer
import org.libreblock.gui.rendering.chunk.mesh.ChunkMeshes
import org.libreblock.gui.rendering.chunk.util.ChunkRendererUtil.maxBusyTime

/** Meshes that left the mesh grid. One is unloaded only after the visible list was rebuilt without it, so a frame never draws an unloaded mesh. */
class MeshUnloadingQueue(
    private val renderer: ChunkRenderer,
) {
    private val pending = ArrayDeque<ChunkMeshes>()
    private val retired = ArrayDeque<ChunkMeshes>()
    private val lock = Lock.lock()
    var closed = false
        private set

    val size get() = lock.locked { pending.size + retired.size }

    var updates = 0
        get() {
            val value = field
            field = 0
            return value
        }

    /** Render thread, before the visible list is rebuilt: the meshes queued so far become unloadable. `true` when there are any, so the list must be rebuilt before [work]. */
    fun retire(): Boolean = lock.locked {
        if (pending.isEmpty()) return@locked false
        retired += pending
        pending.clear()
        return@locked true
    }

    /** Unloads retired meshes within the frame's time. */
    fun work() = lock.locked {
        if (retired.isEmpty()) return@locked

        val start = now()
        val maxTime = renderer.maxBusyTime

        var index = 0
        while (retired.isNotEmpty()) {
            if (index++ % MeshLoadingQueue.BATCH_SIZE == 0 && now() - start >= maxTime) break

            retired.removeFirst().unload()
            updates++
        }
    }

    private fun flush() = lock.locked {
        retired += pending
        pending.clear()
        while (retired.isNotEmpty()) retired.removeFirst().unload()
    }

    /** Render thread, once nothing is drawn any more: unloads everything; meshes queued later are unloaded through the render queue. */
    fun close() {
        lock.locked { closed = true }
        flush()
    }

    private fun onQueued() {
        if (closed) renderer.context.queue += { flush() }
    }

    operator fun plusAssign(mesh: ChunkMeshes) = lock.locked { pending += mesh; onQueued() }

    operator fun plusAssign(meshes: Collection<ChunkMeshes>) = lock.locked { pending += meshes; onQueued() }
}
