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

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.renderer.MeshBlockEntityRenderer
import org.libreblock.gui.rendering.shader.pack.PackShaderFamilies
import org.libreblock.gui.rendering.system.base.MeshUtil.buffer
import org.libreblock.gui.rendering.system.base.settings.DefaultSettings
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.builder.quad.QuadMeshBuilder
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import kotlin.math.sqrt

/** Beacon beam geometry of rendering/block-entity-models, shared by beacons, end gateways and test instances. */
object BeamDrawer {
    val BEACON = minecraft("entity/beacon/beacon_beam").texture()
    val GATEWAY = minecraft("entity/end_portal/end_gateway_beam").texture()
    private val SOLID = RenderSettings()
    private val GLOW = DefaultSettings.TRANSLUCENT.copy(depthMask = false)

    fun register(context: RenderContext) {
        context.textures.static.create(BEACON)
        context.textures.static.create(GATEWAY)
    }

    fun radiusScale(context: RenderContext, position: BlockPosition): Float {
        val camera = context.camera.view.view.eyePosition
        val x = camera.x - (position.x + 0.5)
        val z = camera.z - (position.z + 0.5)
        return BlockEntityRenderLogic.beaconRadiusScale(sqrt(x * x + z * z).toFloat(), BlockEntityRenderSystem.of(context).usingSpyglass)
    }

    /** Draws one beam segment: the turning solid layer now, the glow with the translucent draws. */
    fun draw(system: BlockEntityRenderSystem, position: BlockPosition, textureName: ResourceLocation, start: Float, length: Float, scale: Float, solid: Float, glow: Float, color: Int, animationTime: Float) {
        val texture = system.context.textures.static[textureName]?.takeIf { it.state == TextureStates.LOADED } ?: return
        draw(system, position, texture, SOLID, BlockEntityRenderLogic.beamSolid(start, length, scale, solid, animationTime), color)
        system.context.system.reset()
        val vertices = BlockEntityRenderLogic.beamGlow(start, length, scale, glow, animationTime)
        system.glows += { draw(system, position, texture, GLOW, vertices, BlockEntityRenderLogic.glowColor(color)) }
    }

    /** A consecutive group of beacons shares one solid mesh and one glow mesh, in their original order. */
    internal class BeaconBatch(private val system: BlockEntityRenderSystem) {
        private class Layers(context: RenderContext, val texture: Texture) {
            val solid = Builder(context, 128)
            val glow = Builder(context, 128)

            fun drop() {
                solid.drop()
                glow.drop()
            }
        }

        private val identity = Mat4f()
        private var pending: Layers? = null
        private val glowMeshes = ArrayList<Mesh>()

        fun add(position: BlockPosition, start: Float, length: Float, radiusScale: Float, color: Int, animationTime: Float) {
            val layers = pending ?: run {
                val texture = system.context.textures.static[BEACON]?.takeIf { it.state == TextureStates.LOADED } ?: return
                Layers(system.context, texture).also { pending = it }
            }
            val origin = system.camera(position)
            layers.solid.add(BlockEntityRenderLogic.beamSolid(start, length, 1.0f, 0.2f * radiusScale, animationTime), color, origin)
            layers.glow.add(BlockEntityRenderLogic.beamGlow(start, length, 1.0f, 0.25f * radiusScale, animationTime), BlockEntityRenderLogic.glowColor(color), origin)
        }

        fun flush() {
            val layers = pending ?: return
            pending = null
            try {
                system.load()
                system.context.system.set(SOLID)
                if (!pack(system, layers.texture, SOLID, layers.solid.beams, layers.solid.vertices)) {
                    val solid = layers.solid.bake()
                    try {
                        solid.load()
                        draw(system, identity, layers.texture, solid)
                    } finally {
                        solid.dispose()
                    }
                }
                system.context.system.reset()

                val glow = layers.glow.bake()
                glow.load()
                glowMeshes += glow
                val texture = layers.texture
                val beams = layers.glow.beams
                val vertices = layers.glow.vertices
                system.glows += {
                    system.context.system.set(GLOW)
                    if (!pack(system, texture, GLOW, beams, vertices)) draw(system, identity, texture, glow)
                }
            } finally {
                layers.drop()
            }
        }

        fun clear() {
            pending?.drop()
            pending = null
            for (mesh in glowMeshes) mesh.dispose()
            glowMeshes.clear()
        }
    }

    /** The [vertices] of a beam at [origin] in the space of the camera's offset */
    class Beam(val vertices: List<BlockEntityRenderLogic.BeamVertex>, val argb: Int, val origin: Vec3f)

    /** Draws all [beams] with the shaders of a resource pack, false if the client's own has to; the render state is set */
    private fun pack(system: BlockEntityRenderSystem, texture: Texture, settings: RenderSettings, beams: List<Beam>?, vertices: Int): Boolean {
        val effects = system.context.packEffects ?: return false
        if (beams != null && effects.beams(beams, texture, translucent = settings.blending)) return true
        effects.skipWorld(vertices, PackShaderFamilies.BLOCK.stride)
        return false
    }

    private fun draw(system: BlockEntityRenderSystem, position: BlockPosition, texture: Texture, settings: RenderSettings, vertices: List<BlockEntityRenderLogic.BeamVertex>, color: Int) {
        val origin = system.camera(position)
        system.context.system.set(settings)
        if (pack(system, texture, settings, listOf(Beam(vertices, color, origin)), vertices.size)) return
        val mesh = Builder(system.context, vertices.size / 4).apply { add(vertices, color, Vec3f.EMPTY) }.bake()
        try {
            mesh.load()
            draw(system, MeshBlockEntityRenderer.translation(origin), texture, mesh)
        } finally {
            mesh.dispose()
        }
    }

    private fun draw(system: BlockEntityRenderSystem, matrix: Mat4f, texture: Texture, mesh: Mesh) {
        val context = system.context
        val shader = system.beam
        shader.use()
        context.camera.fog.use(shader)
        shader.matrix = matrix
        shader.texture = texture.shaderId
        shader.uvEnd = texture.renderData.transformUV(Vec2f(1.0f, 1.0f))
        mesh.draw()
    }

    private class Builder(context: RenderContext, estimate: Int) : QuadMeshBuilder(context, BeamMeshStruct, estimate) {
        /** What [add] took, for the shaders of resource packs; null without them */
        val beams = if (context.packEffects == null) null else ArrayList<Beam>()
        var vertices = 0
            private set

        fun add(vertices: List<BlockEntityRenderLogic.BeamVertex>, argb: Int, origin: Vec3f) {
            this.vertices += vertices.size
            beams?.add(Beam(vertices, argb, origin))
            val color = RGBAColor((argb ushr 16) and 0xFF, (argb ushr 8) and 0xFF, argb and 0xFF, (argb ushr 24) and 0xFF).rgba.buffer()
            val data = data
            for ((index, vertex) in vertices.withIndex()) {
                data.add(vertex.x + origin.x, vertex.y + origin.y, vertex.z + origin.z, color, vertex.u, vertex.v)
                if (index % 4 == 3) addIndexQuad(front = false, reverse = true)
            }
        }
    }

    data class BeamMeshStruct(
        val position: Vec3f,
        val color: RGBAColor,
        val uv: Vec2f,
    ) {
        companion object : MeshStruct(BeamMeshStruct::class)
    }
}
