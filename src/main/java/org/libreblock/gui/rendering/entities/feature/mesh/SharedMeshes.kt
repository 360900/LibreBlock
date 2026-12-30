/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.entities.feature.mesh

import de.bixilon.kutil.concurrent.lock.Lock
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import org.libreblock.gui.rendering.chunk.entities.model.EndCubePass
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.models.item.SortedItemMesh
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.MeshStates

/** One mesh for all entities that draw the same item or block; it is freed when the last of them drops it. */
class SharedMeshes(private val dispose: (Mesh) -> Unit) {
    constructor(renderer: EntitiesRenderer) : this({ mesh -> renderer.queue += { mesh.dispose() } })

    private val lock = Lock.lock()
    private val entries = HashMap<Any, Entry>()

    internal val size get() = lock.locked { entries.size }

    /** A [mesh] (null without quads) and what its building found out; it is within [radius] of its origin. */
    class Model(val mesh: Mesh?, val endCubes: List<EndCubePass> = emptyList(), val minY: Float = 0.0f, val radius: Float = Float.MAX_VALUE)

    private class Entry(val key: Any, val model: Model) {
        val mesh = model.mesh!!
        var users = 0
    }

    /** The model of [key], whose mesh is the caller's own handle: loaded, drawn and disposed like any mesh. [build] may run on several workers at once. */
    fun get(key: Any, build: () -> Model): Model {
        lock.locked { entries[key]?.let { it.users++; it } }?.let { return it.handle() }
        val built = build()
        val mesh = built.mesh ?: return built
        if (mesh is SortedItemMesh) return built // ordered for one view
        val entry = lock.locked { entries.getOrPut(key) { Entry(key, built) }.also { it.users++ } }
        if (entry.mesh !== mesh) mesh.drop()
        return entry.handle()
    }

    /** Later calls build anew, such as after a texture reload; drawn meshes stay until they are dropped. */
    fun forget() = lock.locked { entries.clear() }

    private fun Entry.handle() = Model(Handle(this), model.endCubes, model.minY, model.radius)

    private fun release(entry: Entry) {
        lock.locked {
            if (--entry.users > 0) return
            entries.remove(entry.key, entry)
        }
        dispose(entry.mesh)
    }

    private inner class Handle(private val entry: Entry) : Mesh(entry.mesh.buffer) {
        init {
            item = entry.mesh.item
        }

        override fun load() {
            assert(state == MeshStates.PREPARING) { "Invalid mesh state: $state" }
            if (entry.mesh.state == MeshStates.PREPARING) entry.mesh.load()
            state = MeshStates.LOADED
        }

        override fun draw() {
            assert(state == MeshStates.LOADED) { "Invalid mesh state: $state" }
            entry.mesh.draw()
        }

        override fun unload() {
            assert(state == MeshStates.LOADED) { "Invalid mesh state: $state" }
            state = MeshStates.UNLOADED
            release(entry)
        }

        override fun drop() {
            if (state == MeshStates.UNLOADED) return
            state = MeshStates.UNLOADED
            release(entry)
        }
    }
}
