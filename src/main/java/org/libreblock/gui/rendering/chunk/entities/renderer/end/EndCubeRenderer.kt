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
package org.libreblock.gui.rendering.chunk.entities.renderer.end

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.EndGatewayBlockEntity
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.time.WorldTime
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.model.BlockStateForms
import org.libreblock.gui.rendering.chunk.entities.renderer.MeshBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.beam.BeamDrawer
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.integrated.GenericColorMeshBuilder

/** End portal (up and down faces of a 0.375 slab) and end gateway (culled unit cube with its beam). */
class EndCubeRenderer(entity: BlockEntity, context: RenderContext) : MeshBlockEntityRenderer<BlockEntity>(entity, context) {
    private val gateway = entity is EndGatewayBlockEntity

    override fun draw(system: BlockEntityRenderSystem) {
        val faces = if (gateway) visibleFaces() else BlockEntityRenderLogic.END_PORTAL_FACES
        val matrix = cameraMatrix()
        if (!gateway) matrix *= BlockStateForms.END_PORTAL
        mesh("cube", faces) { cube(context, faces) }?.let { draw(system, it, matrix.unsafe) }

        if (entity !is EndGatewayBlockEntity) return
        val beam = BlockEntityRenderLogic.gatewayBeam(entity.age, entity.cooldown, system.partial, context.requireSession().world.dimension.maxY) ?: return
        val time = BlockEntityRenderLogic.beaconTime(system.gameTime, system.partial)
        val color = if (beam.magenta) -3715395 else -7785800
        BeamDrawer.draw(system, entity.position, BeamDrawer.GATEWAY, -beam.height.toFloat(), beam.height * 2.0f, beam.amount, 0.15f, 0.175f, color, time)
    }

    private fun visibleFaces(): Set<Directions> {
        val world = context.requireSession().world
        return Directions.VALUES.filterTo(HashSet()) { direction -> world[entity.position + direction]?.let { BlockStateFlags.FULL_OPAQUE in it.flags } != true }
    }

    companion object {
        val SKY = minecraft("environment/end_sky").texture()
        val PORTAL = minecraft("entity/end_portal/end_portal").texture()

        fun register(context: RenderContext) {
            context.textures.static.create(SKY)
            context.textures.static.create(PORTAL)
        }

        /** Draws [mesh] with the end portal render type (two textures, no model light) under [matrix]. */
        fun draw(system: BlockEntityRenderSystem, mesh: Mesh, matrix: Mat4f) {
            val context = system.context
            val sky = context.textures.static[SKY]?.takeIf { it.state == TextureStates.LOADED } ?: return
            val portal = context.textures.static[PORTAL]?.takeIf { it.state == TextureStates.LOADED } ?: return
            context.system.reset(faceCulling = false)
            val shader = system.portal
            shader.use()
            shader.matrix = matrix
            shader.sky = sky.shaderId
            shader.skyUVEnd = sky.renderData.transformUV(Vec2f(1.0f, 1.0f))
            shader.portal = portal.shaderId
            shader.portalUVEnd = portal.renderData.transformUV(Vec2f(1.0f, 1.0f))
            shader.time = context.session?.world?.let { WorldTime.shaderTime(it.time.age, it.environment.partial) } ?: 0.0f
            mesh.draw()
        }

        fun cube(context: RenderContext, faces: Set<Directions>): Mesh? {
            if (faces.isEmpty()) return null
            val builder = GenericColorMeshBuilder(context, faces.size)
            for ((direction, positions) in BlockEntityRenderLogic.END_CUBE_FACES) {
                if (direction !in faces) continue
                for (vertex in 0 until 4) builder.addVertex(positions, vertex * 3, ChatColors.WHITE)
                builder.addIndexQuad()
            }
            return builder.bake()
        }
    }
}
