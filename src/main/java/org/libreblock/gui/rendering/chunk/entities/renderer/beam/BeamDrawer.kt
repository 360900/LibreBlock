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

package org.libreblock.gui.rendering.chunk.entities.renderer.beam

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.renderer.MeshBlockEntityRenderer
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.util.mesh.integrated.SimpleTextureMeshBuilder
import kotlin.math.sqrt

/** Beacon beam geometry of rendering/block-entity-models, shared by beacons, end gateways and test instances. */
object BeamDrawer {
    val BEACON = minecraft("entity/beacon/beacon_beam").texture()
    val GATEWAY = minecraft("entity/end_portal/end_gateway_beam").texture()

    fun register(context: RenderContext) {
        context.textures.static.create(BEACON)
        context.textures.static.create(GATEWAY)
    }

    fun radiusScale(context: RenderContext, position: BlockPosition): Float {
        val camera = context.requireSession().camera.entity.renderInfo.position
        val x = camera.x - (position.x + 0.5)
        val z = camera.z - (position.z + 0.5)
        return BlockEntityRenderLogic.beaconRadiusScale(sqrt(x * x + z * z).toFloat(), BlockEntityRenderSystem.of(context).usingSpyglass)
    }

    /** Draws one beam segment: the turning solid layer, then the translucent glow layer. */
    fun draw(system: BlockEntityRenderSystem, position: BlockPosition, textureName: ResourceLocation, start: Float, length: Float, scale: Float, solid: Float, glow: Float, color: Int, animationTime: Float) {
        val context = system.context
        val texture = context.textures.static[textureName]?.takeIf { it.state == TextureStates.LOADED } ?: return
        val shader = system.beam
        shader.use()
        context.camera.fog.use(shader)
        shader.matrix = MeshBlockEntityRenderer.translation(system.camera(position))
        shader.texture = texture.shaderId
        shader.uvEnd = texture.renderData.transformUV(Vec2f(1.0f, 1.0f))

        context.system.reset(faceCulling = false)
        draw(context, texture, BlockEntityRenderLogic.beamSolid(start, length, scale, solid, animationTime), color)
        context.system.reset(faceCulling = false, blending = true, depthMask = false, sourceRGB = BlendingFunctions.SOURCE_ALPHA, destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA, destinationAlpha = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA)
        draw(context, texture, BlockEntityRenderLogic.beamGlow(start, length, scale, glow, animationTime), BlockEntityRenderLogic.glowColor(color))
        context.system.reset()
    }

    private fun draw(context: RenderContext, texture: Texture, vertices: List<BlockEntityRenderLogic.BeamVertex>, argb: Int) {
        val color = RGBAColor((argb ushr 16) and 0xFF, (argb ushr 8) and 0xFF, argb and 0xFF, (argb ushr 24) and 0xFF)
        val builder = SimpleTextureMeshBuilder(context)
        builder.ensureSize(vertices.size / 4)
        for ((index, vertex) in vertices.withIndex()) {
            builder.addVertex(vertex.x, vertex.y, vertex.z, texture, Vec2f(vertex.u, vertex.v), color)
            if (index % 4 == 3) builder.addIndexQuad()
        }
        val mesh = builder.bake()
        mesh.load()
        mesh.draw()
        mesh.unload()
    }
}
