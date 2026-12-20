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
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.chunk.mesh.ChunkMeshes

/** The mesh grid: compiled meshes by section, and the fade start of every section whose mesh is empty. */
class LoadedMeshes(
    private val renderer: ChunkRenderer,
) {
    private val meshes: MutableMap<ChunkPosition, Int2ObjectOpenHashMap<ChunkMeshes>> = HashMap(1000)

    /** Fade starts of sections with the empty mesh by column and section height: a first empty mesh starts the fade, an empty recompile keeps it until the column is dropped. */
    private val fades: MutableMap<ChunkPosition, Int2LongOpenHashMap> = HashMap()
    private val lock = RWLock.rwlock()


    val size get() = meshes.size
    val sections get() = lock.acquired { meshes.values.sumOf { it.size } }

    fun hasColumn(position: ChunkPosition) = lock.acquired { meshes[position]?.isNotEmpty() == true }

    operator fun get(position: SectionPosition) = lock.acquired { meshes[position.chunkPosition]?.get(position.y) }

    /** The wall-clock ms the section first got a mesh, empty or not, or null without one. */
    fun fadeStart(position: SectionPosition): Long? = lock.acquired {
        meshes[position.chunkPosition]?.get(position.y)?.let { return@acquired it.fadeStart }
        fades[position.chunkPosition]?.let { if (it.containsKey(position.y)) it.get(position.y) else null }
    }

    fun forEach(column: ChunkPosition, action: (ChunkMeshes) -> Unit) {
        val meshes = lock.acquired { meshes[column]?.values?.toList() } ?: return
        meshes.forEach(action)
    }

    private fun takeFade(position: SectionPosition): Long? {
        val column = fades[position.chunkPosition] ?: return null
        if (!column.containsKey(position.y)) return null
        val fade = column.remove(position.y)
        if (column.isEmpty()) fades -= position.chunkPosition
        return fade
    }

    operator fun plusAssign(mesh: ChunkMeshes) {
        val previous = lock.locked {
            val previous = meshes.getOrPut(mesh.position.chunkPosition) { Int2ObjectOpenHashMap() }.put(mesh.position.y, mesh)
            mesh.fadeStart = previous?.fadeStart ?: takeFade(mesh.position) ?: System.currentTimeMillis()
            previous
        }
        if (previous != null) renderer.unloadingQueue += previous
        renderer.sections.onInstalled(mesh.position)
    }

    /** The section got the empty mesh: its mesh is dropped and its fade start kept, or the fade starts now if it had no mesh. */
    operator fun minusAssign(position: SectionPosition) {
        val mesh = lock.locked {
            val meshes = this.meshes[position.chunkPosition]
            val mesh = meshes?.remove(position.y)
            if (meshes != null && meshes.isEmpty()) {
                this.meshes -= position.chunkPosition
            }
            val fades = fades.getOrPut(position.chunkPosition) { Int2LongOpenHashMap() }
            if (mesh != null) fades.put(position.y, mesh.fadeStart) else if (!fades.containsKey(position.y)) fades.put(position.y, System.currentTimeMillis())
            mesh
        } ?: return

        renderer.unloadingQueue += mesh
        renderer.cache -= position
        renderer.sections.changed = true
    }

    operator fun minusAssign(position: ChunkPosition) {
        val meshes = lock.locked {
            fades -= position
            meshes.remove(position)
        } ?: return

        renderer.unloadingQueue += meshes.values
        renderer.cache -= position
        renderer.sections.changed = true
    }

    fun clear() = lock.locked {
        for (meshes in meshes.values) {
            renderer.unloadingQueue += meshes.values
        }
        meshes.clear()
        fades.clear()
        renderer.sections.changed = true
    }
}
