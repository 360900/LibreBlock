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

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.markers.GameTestHighlightRenderer
import org.libreblock.gui.rendering.debug.GizmoMesh
import org.libreblock.gui.rendering.debug.LabelTexts
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.system.base.layer.RenderLayer
import org.libreblock.gui.rendering.util.mesh.Mesh

/** Draws the translucent gizmos block entities [submit] during the block entity layer in the translucent gizmo phase, and their always on top marker [text]. */
class BlockEntityGizmoRenderer(override val context: RenderContext) : WorldRenderer {
    override val layers = LayerSettings()
    private val textShader get() = context.shaders.billboardTextShader
    private val meshes: MutableList<Mesh> = mutableListOf()
    private val texts: MutableList<Text> = mutableListOf()

    private class Text(val mesh: Mesh, val position: Vec3f, val width: Float)

    fun submit(mesh: Mesh) {
        meshes += mesh
    }

    /** White text [mesh] of [width], centered at the camera relative [position]. */
    fun text(mesh: Mesh, position: Vec3f, width: Float) {
        texts += Text(mesh, position, width)
    }

    override fun postInit(latch: AbstractLatch) {
        // loads the shared text shader before the first frame
        context.shaders.billboardTextShader
    }

    override fun registerLayers() {
        layers.register(GizmoMesh.TranslucentLayer(GizmoMesh.PRIORITY), context.shaders.genericColorShader, {
            context.shaders.genericColorShader.useLayered(context)
            for (mesh in meshes) mesh.draw()
        }, skip = { meshes.isEmpty() })
        layers.register(TextLayer, null, this::drawTexts, skip = { texts.isEmpty() })
    }

    private fun drawTexts() {
        context.system.set(GameTestHighlightRenderer.TEXT)
        val textShader = textShader
        textShader.use()
        // the shared shader keeps the fog flag of the last labels drawn with it, these are never fogged
        textShader.fogged = 0
        val rotation = context.camera.view.view.rotation
        for (text in texts) {
            LabelTexts.draw(context, textShader, text.mesh, GameTestHighlightRenderer.textMatrix(text.position, rotation, text.width), ChatColors.WHITE.rgb())
        }
    }

    override fun prePrepareDraw() {
        meshes.clear()
        texts.clear()
    }

    override fun unload() {
        meshes.clear()
        texts.clear()
    }

    private object TextLayer : RenderLayer {
        override val settings get() = GameTestHighlightRenderer.TEXT
        override val priority get() = 10000
        override val oitPhase get() = RenderLayer.OitPhase.ON_TOP
    }

    companion object : RendererBuilder<BlockEntityGizmoRenderer> {
        override fun build(context: RenderContext) = BlockEntityGizmoRenderer(context)
    }
}
