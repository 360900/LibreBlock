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

package org.libreblock.gui.rendering.chunk

import de.bixilon.kutil.concurrent.lock.LockUtil.acquired
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.concurrent.lock.RWLock
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.chunk.mesh.ChunkMeshes

/** The mesh grid: compiled meshes by section. */
class LoadedMeshes(
    private val renderer: ChunkRenderer,
) {
    private val meshes: MutableMap<ChunkPosition, Int2ObjectOpenHashMap<ChunkMeshes>> = HashMap(1000)
    private val lock = RWLock.rwlock()


    val size get() = meshes.size
    val sections get() = lock.acquired { meshes.values.sumOf { it.size } }

    fun hasColumn(position: ChunkPosition) = lock.acquired { meshes[position]?.isNotEmpty() == true }

    operator fun get(position: SectionPosition) = lock.acquired { meshes[position.chunkPosition]?.get(position.y) }

    fun forEach(column: ChunkPosition, action: (ChunkMeshes) -> Unit) {
        val meshes = lock.acquired { meshes[column]?.values?.toList() } ?: return
        meshes.forEach(action)
    }

    operator fun plusAssign(mesh: ChunkMeshes) {
        val previous = lock.locked { meshes.getOrPut(mesh.position.chunkPosition) { Int2ObjectOpenHashMap() }.put(mesh.position.y, mesh) }
        mesh.fadeStart = previous?.fadeStart ?: System.currentTimeMillis()
        if (previous != null) renderer.unloadingQueue += previous
        renderer.sections.onInstalled(mesh.position)
    }

    operator fun minusAssign(position: SectionPosition) {
        val mesh = lock.locked {
            val meshes = this.meshes[position.chunkPosition] ?: return
            val mesh = meshes.remove(position.y) ?: return
            if (meshes.isEmpty()) {
                this.meshes -= position.chunkPosition
            }
            return@locked mesh
        }

        renderer.unloadingQueue += mesh
        renderer.cache -= position
        renderer.sections.changed = true
    }

    operator fun minusAssign(position: ChunkPosition) {
        val meshes = lock.locked { meshes.remove(position) } ?: return

        renderer.unloadingQueue += meshes.values
        renderer.cache -= position
        renderer.sections.changed = true
    }

    fun clear() = lock.locked {
        for (meshes in meshes.values) {
            renderer.unloadingQueue += meshes.values
        }
        meshes.clear()
        renderer.sections.changed = true
    }
}
