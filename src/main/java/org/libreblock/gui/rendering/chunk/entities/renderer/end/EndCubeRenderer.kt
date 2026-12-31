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

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.primitive.FloatUtil.rad
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.EndGatewayBlockEntity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.ambient.BlockEmitters
import org.libreblock.data.world.time.WorldTime
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.model.BlockStateForms
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelEmitter
import org.libreblock.gui.rendering.chunk.entities.model.EndCubeEffect
import org.libreblock.gui.rendering.chunk.entities.model.EndCubePass
import org.libreblock.gui.rendering.chunk.entities.renderer.MeshBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.beam.BeamDrawer
import org.libreblock.gui.rendering.chunk.entities.shader.EndLayerShader
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.shader.pack.PackShaderFamilies
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.builder.quad.QuadConsumer
import org.libreblock.gui.rendering.util.mesh.integrated.PositionOnlyMeshBuilder
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import kotlin.math.cos
import kotlin.math.sin

/** End portal (up and down faces of a 0.375 slab) and end gateway (culled unit cube with its beam). */
class EndCubeRenderer(entity: BlockEntity, context: RenderContext) : MeshBlockEntityRenderer<BlockEntity>(entity, context) {
    private val gateway = entity is EndGatewayBlockEntity

    override fun draw(system: BlockEntityRenderSystem) {
        val faces = if (gateway) visibleFaces() else BlockEntityRenderLogic.END_PORTAL_FACES
        val matrix = cameraMatrix()
        if (!gateway) matrix *= BlockStateForms.END_PORTAL
        mesh("cube", faces) { cube(context, faces) }?.let { draw(system, it, matrix.unsafe, gateway, faces = faces) }

        if (entity !is EndGatewayBlockEntity) return
        val beam = BlockEntityRenderLogic.gatewayBeam(entity.age, entity.cooldown, system.partial, context.requireSession().world.dimension.maxY) ?: return
        val time = BlockEntityRenderLogic.beaconTime(system.gameTime, system.partial)
        val color = if (beam.magenta) -3715395 else -7785800
        BeamDrawer.draw(system, entity.position, BeamDrawer.GATEWAY, -beam.height.toFloat(), beam.height * 2.0f, beam.amount, 0.15f, 0.175f, color, time)
    }

    private fun visibleFaces(): Set<Directions> {
        val world = context.requireSession().world
        return Directions.VALUES.filterTo(HashSet()) { direction -> !BlockEmitters.canCull(entity.state, world[entity.position + direction], direction) }
    }

    companion object {
        val SKY = minecraft("environment/end_sky").texture()
        val PORTAL = minecraft("entity/end_portal/end_portal").texture()

        fun register(context: RenderContext) {
            context.textures.static.create(SKY)
            context.textures.static.create(PORTAL)
        }

        const val PORTAL_LAYERS = 15
        const val GATEWAY_LAYERS = 16
        val COLORS = arrayOf(
            Vec3f(0.022087f, 0.098399f, 0.110818f),
            Vec3f(0.011892f, 0.095924f, 0.089485f),
            Vec3f(0.027636f, 0.101689f, 0.100326f),
            Vec3f(0.046564f, 0.109883f, 0.114838f),
            Vec3f(0.064901f, 0.117696f, 0.097189f),
            Vec3f(0.063761f, 0.086895f, 0.123646f),
            Vec3f(0.084817f, 0.111994f, 0.166380f),
            Vec3f(0.097489f, 0.154120f, 0.091064f),
            Vec3f(0.106152f, 0.131144f, 0.195191f),
            Vec3f(0.097721f, 0.110188f, 0.187229f),
            Vec3f(0.133516f, 0.138278f, 0.148582f),
            Vec3f(0.070006f, 0.243332f, 0.235792f),
            Vec3f(0.196766f, 0.142899f, 0.214696f),
            Vec3f(0.047281f, 0.315338f, 0.321970f),
            Vec3f(0.204675f, 0.390010f, 0.302066f),
            Vec3f(0.080955f, 0.314821f, 0.661491f),
        )

        /** Portal texture coordinates of parallax [layer] at projected screen coordinates ([u], [v]), as end_portal.fsh computes them. */
        fun layerUV(layer: Int, u: Float, v: Float, time: Float): Vec2f {
            val angle = ((layer * layer * 4321 + layer * 9) * 2 % 360).toFloat().rad
            val scale = (4.5f - layer / 4.0f) * 2.0f
            val x = scale * (u * cos(angle) - v * sin(angle)) + 17.0f / layer
            val y = scale * (u * sin(angle) + v * cos(angle)) + (2.0f + layer / 1.5f) * (time * 1.5f)
            return Vec2f(0.5f * x + 0.25f, 0.5f * y + 0.25f)
        }

        /** Sets the textures and time of [shader]'s layers; false while a texture is not uploaded. */
        fun setup(context: RenderContext, shader: EndLayerShader): Boolean {
            val sky = context.textures.static[SKY]?.takeIf { it.uploaded } ?: return false
            val portal = context.textures.static[PORTAL]?.takeIf { it.uploaded } ?: return false
            shader.sky = sky.shaderId
            shader.skyUVEnd = sky.renderData.transformUV(Vec2f(1.0f, 1.0f))
            shader.portal = portal.shaderId
            shader.portalUVEnd = portal.renderData.transformUV(Vec2f(1.0f, 1.0f))
            shader.time = context.session?.world?.let { WorldTime.shaderTime(it.time.age, it.environment.partial) } ?: 0.0f
            return true
        }

        /** Draws [mesh], a cube with [faces] unless it is another shape, with the end portal render type (two textures, no model light) under [matrix]; [projection] as in [drawItems]. */
        fun draw(system: BlockEntityRenderSystem, mesh: Mesh, matrix: Mat4f, gateway: Boolean, settings: RenderSettings = RenderSettings.DEFAULT, faces: Set<Directions> = emptySet(), projection: Mat4f? = null) {
            val context = system.context
            val shader = system.portal
            if (!setup(context, shader)) return
            context.system.set(settings)
            val effects = context.packEffects
            if (faces.isNotEmpty() && effects?.portal(faces, matrix, gateway, context.textures.static[SKY]!!, context.textures.static[PORTAL]!!, projection) == true) return
            if (faces.isNotEmpty() && effects != null) {
                val vertices = faces.size * 4
                if (projection != null) effects.skipHand(vertices, PackShaderFamilies.PLAIN.stride) else effects.skipWorld(vertices, PackShaderFamilies.PLAIN.stride)
            }
            shader.use()
            shader.matrix = matrix
            shader.layers = if (gateway) GATEWAY_LAYERS else PORTAL_LAYERS
            mesh.draw()
        }

        fun cube(context: RenderContext, faces: Set<Directions>): Mesh? {
            if (faces.isEmpty()) return null
            val builder = PositionOnlyMeshBuilder(context, faces.size)
            for ((direction, positions) in BlockEntityRenderLogic.END_CUBE_FACES) {
                if (direction !in faces) continue
                for (vertex in 0 until 4) builder.addVertex(positions, vertex * 3)
                index(builder)
            }
            return builder.bake()
        }

        /** Draws an item form of the end cube with the end portal or end gateway render type. */
        fun drawItem(context: RenderContext, matrix: Mat4f, effect: EndCubeEffect, projection: Mat4f? = null) {
            val system = BlockEntityRenderSystem.of(context).apply { load() }
            draw(system, system.endCube, matrix, effect.gateway, faces = BlockEntityRenderLogic.END_CUBE_FACES.keys, projection = projection)
        }

        /** Draws [passes] under [matrix]; [projection] overrides the portal shader's view-projection for hand-space draws and is restored afterwards. */
        fun drawItems(context: RenderContext, matrix: Mat4f, passes: List<EndCubePass>, projection: Mat4f? = null) {
            if (passes.isEmpty()) return
            val system = BlockEntityRenderSystem.of(context).apply { load() }
            val portal = system.portal
            val previousProjection = portal.viewProjectionMatrix
            if (projection != null) portal.viewProjectionMatrix = projection
            try {
                for (pass in passes) drawItem(context, MMat4f(matrix).apply { this *= pass.matrix }.unsafe, pass.effect, projection)
            } finally {
                if (projection != null) portal.viewProjectionMatrix = previousProjection
            }
        }

        /** The outline variant of the six faces: every vertex at UV 0,0 of the opaque [texture]. */
        fun outline(consumer: BlockVertexConsumer, texture: ShaderTexture, matrix: Mat4f? = null) {
            for (positions in BlockEntityRenderLogic.END_CUBE_FACES.values) {
                val transformed = if (matrix == null) positions else FloatArray(12).also { out ->
                    for (vertex in 0 until 4) {
                        val point = CodeModelEmitter.transform(matrix, positions[vertex * 3], positions[vertex * 3 + 1], positions[vertex * 3 + 2])
                        out[vertex * 3] = point.x; out[vertex * 3 + 1] = point.y; out[vertex * 3 + 2] = point.z
                    }
                }
                consumer.ensureSize(1)
                consumer.addQuad(Vec3f.EMPTY, transformed, PackedUVArray(), texture, 0, ChatColors.WHITE.rgb(), IntArray(4))
            }
        }

        /** Rule 70 lists corners counter-clockwise seen from outside, the reverse of the engine's front quad order. */
        fun index(builder: QuadConsumer) = builder.addIndexQuad(front = false, reverse = true)
    }
}
