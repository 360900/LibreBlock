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

package org.libreblock.gui.rendering.util.mesh

import org.libreblock.gui.rendering.renderer.drawable.Drawable
import org.libreblock.gui.rendering.shader.pack.model.PackItemVertices
import org.libreblock.gui.rendering.system.base.buffer.vertex.VertexBuffer
import org.libreblock.util.Cleanup

open class Mesh(
    buffer: VertexBuffer,
) : Drawable {
    var buffer = buffer
        protected set
    var state = MeshStates.PREPARING
        protected set

    /** The quads for the item shaders of a resource pack, null unless one was selected when the mesh was built */
    var item: PackItemVertices? = null

    open fun load() {
        assert(state == MeshStates.PREPARING) { "Invalid mesh state: $state" }
        try {
            buffer.init()
        } catch (error: Throwable) {
            Cleanup(error).apply { step(::drop) }.finish()
            throw error
        }
        state = MeshStates.LOADED
    }

    open fun unload() {
        assert(state == MeshStates.LOADED) { "Invalid mesh state: $state" }
        state = MeshStates.UNLOADED
        buffer.unload()
    }

    override fun draw() {
        assert(state == MeshStates.LOADED) { "Invalid mesh state: $state" }
        return buffer.draw()
    }

    open fun drawInstanced(instances: Int) {
        assert(state == MeshStates.LOADED) { "Invalid mesh state: $state" }
        buffer.drawInstanced(instances)
    }

    /** Frees a mesh that was never uploaded or whose upload failed. */
    open fun drop() {
        if (state == MeshStates.UNLOADED) return
        assert(state == MeshStates.PREPARING) { "Invalid mesh state: $state" }
        state = MeshStates.UNLOADED
        buffer.drop()
    }

    open fun dispose() {
        when (state) {
            MeshStates.PREPARING -> drop()
            MeshStates.LOADED -> unload()
            MeshStates.UNLOADED -> Unit
        }
    }
}
