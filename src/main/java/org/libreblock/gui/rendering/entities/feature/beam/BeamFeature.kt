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

package org.libreblock.gui.rendering.entities.feature.beam

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.entities.feature.mesh.MeshedFeature
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.light.CardinalLights
import org.libreblock.gui.rendering.system.base.MeshUtil.buffer
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.builder.MeshBuilder
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import kotlin.math.sqrt

/**
 * Textured, lit beam quads of one texture, rebuilt every frame: the end crystal beam render type ([perFace] off, single-sided cardinal
 * light) or entity cutout ([perFace] on); both cull nothing and cut out texels below alpha 0.1 (rendering/shaders-core render type table).
 */
class BeamFeature(renderer: EntityRenderer<*>, private val texture: ResourceLocation, private val perFace: Boolean) : MeshedFeature<Mesh>(renderer) {
    private var light = LightLevel.MAX

    /** A vertex in camera-relative world space with its world-space [normal] and ARGB [color]. */
    class Vertex(val position: Vec3f, val u: Float, val v: Float, val normal: Vec3f, val color: Int)

    /** Replaces the frame's quads, four [vertices] each, lit by [light]; none draws nothing. */
    fun commit(vertices: List<Vertex>, light: LightLevel) {
        this.light = light
        if (vertices.isEmpty()) {
            if (mesh != null) mesh = null
            return
        }
        val builder = object : MeshBuilder(renderer.renderer.context, BeamMeshStruct, PrimitiveTypes.TRIANGLE, vertices.size / 4 * 2) {}
        for (quad in 0 until vertices.size / 4) for (index in QUAD_TRIANGLES) {
            val vertex = vertices[quad * 4 + index]
            val p = vertex.position
            val n = vertex.normal
            val c = vertex.color
            builder.data.add(p.x, p.y, p.z, vertex.u, vertex.v, n.x, n.y, n.z, RGBAColor((c ushr 16) and 0xFF, (c ushr 8) and 0xFF, c and 0xFF, c ushr 24).rgba.buffer())
        }
        mesh = builder.bake()
    }

    override fun isVisible() = super.isVisible() && mesh != null

    override fun draw(mesh: Mesh) {
        val context = renderer.renderer.context
        val texture = context.textures.static[texture]?.takeIf { it.state == TextureStates.LOADED } ?: return
        context.system.set(EntityLayer.Opaque.settings)
        val shader = renderer.renderer.features.beam.shader
        shader.use()
        shader.texture = texture.shaderId
        shader.uvEnd = texture.renderData.transformUV(Vec2f(1.0f, 1.0f))
        shader.light = context.light.map.buffer[light.index]
        shader.perFace = if (perFace) 1 else 0
        shader.lights = CardinalLights.of(renderer.entity.session.world.dimension)
        context.packModels?.skip(mesh, hand = false)
        super.draw(mesh)
    }

    data class BeamMeshStruct(
        val position: Vec3f,
        val uv: Vec2f,
        val normal: Vec3f,
        val color: RGBAColor,
    ) {
        companion object : MeshStruct(BeamMeshStruct::class)
    }

    companion object {
        /** Each quad's corners in order, split into two triangles. */
        val QUAD_TRIANGLES = intArrayOf(0, 1, 2, 2, 3, 0)

        /** [x], [y], [z] through [matrix] as a point. */
        fun point(matrix: Mat4f, x: Float, y: Float, z: Float): Vec3f {
            val v = matrix * Vec4f(x, y, z, 1.0f)
            return Vec3f(v.x, v.y, v.z)
        }

        /** The direction [x], [y], [z] through [matrix], normalized. */
        fun normal(matrix: Mat4f, x: Float, y: Float, z: Float): Vec3f {
            val v = matrix * Vec4f(x, y, z, 0.0f)
            val length = sqrt(v.x * v.x + v.y * v.y + v.z * v.z)
            return if (length == 0.0f) Vec3f(v.x, v.y, v.z) else Vec3f(v.x / length, v.y / length, v.z / length)
        }
    }
}
