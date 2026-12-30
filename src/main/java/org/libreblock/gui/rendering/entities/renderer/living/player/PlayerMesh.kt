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

package org.libreblock.gui.rendering.entities.renderer.living.player

import org.libreblock.gui.rendering.shader.pack.model.ModelVertices
import org.libreblock.gui.rendering.system.base.buffer.vertex.VertexBuffer
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.MeshStates

/**
 * The player mesh in three element ranges: the body parts, then the extra ears from [ears] on, then the cape and elytra from [layers] on,
 * so the ears can be drawn alone in their own pipeline.
 */
class PlayerMesh(
    buffer: VertexBuffer,
    val ears: Int,
    val layers: Int,
) : Mesh(buffer), ModelVertices {
    /** Only the shaders of resource packs need them */
    override val vertices by lazy(LazyThreadSafetyMode.NONE) { buffer.read() }
    override val floats get() = PlayerModelMeshBuilder.PlayerMeshStruct.floats

    /** Draws the body parts. */
    fun drawBody() = draw(0, ears)

    /** Draws only the extra ears. */
    fun drawEars() = draw(ears, layers - ears)

    /** Draws the cape and the elytra. */
    fun drawLayers() = draw(layers, buffer.vertices - layers)

    private fun draw(first: Int, count: Int) {
        assert(state == MeshStates.LOADED) { "Invalid mesh state: $state" }
        val count = minOf(count, buffer.vertices - first)
        if (count > 0) buffer.draw(first, count)
    }
}
