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

package org.libreblock.gui.rendering.chunk.entities

import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.debug.GizmoMesh
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.util.mesh.Mesh

/** Draws the translucent gizmos block entities [submit] during the block entity layer in the translucent gizmo phase. */
class BlockEntityGizmoRenderer(override val context: RenderContext) : WorldRenderer {
    override val layers = LayerSettings()
    private val meshes: MutableList<Mesh> = mutableListOf()

    fun submit(mesh: Mesh) {
        meshes += mesh
    }

    override fun registerLayers() {
        layers.register(GizmoMesh.TranslucentLayer(GizmoMesh.PRIORITY), context.shaders.genericColorShader, {
            context.shaders.genericColorShader.useLayered(context)
            for (mesh in meshes) mesh.draw()
        }, skip = { meshes.isEmpty() })
    }

    override fun prePrepareDraw() = meshes.clear()

    override fun unload() = meshes.clear()

    companion object : RendererBuilder<BlockEntityGizmoRenderer> {
        override fun build(context: RenderContext) = BlockEntityGizmoRenderer(context)
    }
}
