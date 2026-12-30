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

package org.libreblock.gui.rendering.shader.pack.world

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.environment.EnvColor
import org.libreblock.gui.rendering.light.updater.normal.LightTexture
import org.libreblock.gui.rendering.post.UniformType
import org.libreblock.gui.rendering.post.UniformValue
import org.libreblock.gui.rendering.shader.pack.*
import org.libreblock.gui.rendering.shader.pack.model.PackPlace
import org.libreblock.gui.rendering.sky.SkyGeometry
import org.libreblock.gui.rendering.sky.clouds.CloudGrid
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import java.nio.ByteBuffer

/**
 * Draws the sky, the clouds and the lightmap with the shaders of a resource pack. The render state is set by whoever draws.
 * Everything returns false or null for a pair that no selected pack changes; the client draws with its own shader then.
 */
class PackSky(private val backend: PackShaderBackend, private val frame: PackFrame, private val programs: (PackShaderVariant) -> PackProgram?) {
    private val disc by lazy(LazyThreadSafetyMode.NONE) { vertices(PackShaderFamilies.PLAIN, SkyGeometry.DOME) }
    private val fan by lazy(LazyThreadSafetyMode.NONE) { vertices(PackShaderFamilies.COLOR, SkyGeometry.sunriseFanLocal()) { add(if (it == 0) -1 else CLEAR) } }
    private val stars by lazy(LazyThreadSafetyMode.NONE) { vertices(PackShaderFamilies.PLAIN, SkyGeometry.STARS.flatten()) }
    private val end by lazy(LazyThreadSafetyMode.NONE) {
        vertices(PackShaderFamilies.TEXTURE_COLOR, SkyGeometry.END_FACES.flatten()) {
            val uv = SkyGeometry.END_UV[it % 4]
            add(uv.x)
            add(uv.y)
            add(PackVertices.color(END_COLOR))
        }
    }

    private inline fun vertices(format: PackShaderFamilies.Format, points: List<Vec3f>, more: PackVertices.(Int) -> Unit = {}): IntArray {
        val vertices = PackVertices(format.stride, points.size / 4 + 1)
        for ((index, point) in points.withIndex()) {
            vertices.add(point.x, point.y, point.z)
            vertices.more(index)
        }
        return vertices.data
    }

    private fun draw(family: PackShaderFamily, projection: Mat4f, model: Mat4f, color: EnvColor, vertices: IntArray, count: Int, shape: PackShape, texture: PackSampled? = null, id: Int = 0): Boolean {
        val program = programs(family.variants.first()) ?: return false
        frame.sky(projection, model, color)
        frame.fog()
        return backend.shape(program, texture, vertices, count, shape, id)
    }

    fun disc(projection: Mat4f, color: EnvColor) = draw(PackShaderFamilies.SKY, projection, IDENTITY, color, disc, SkyGeometry.DOME.size, PackShape.FAN)

    fun sunrise(projection: Mat4f, model: Mat4f, color: EnvColor) = draw(PackShaderFamilies.POSITION_COLOR, projection, model, color, fan, FAN_VERTICES, PackShape.FAN)

    /** The sun, the end flash or the moon in [phase], a square of half the edge [size] */
    fun celestial(projection: Mat4f, model: Mat4f, color: EnvColor, size: Float, texture: Texture, uv: Array<Vec2f>, phase: Int = 0): Boolean {
        val place = PackPlace.of(texture)
        val vertices = vertices(PackShaderFamilies.TEXTURE, SkyGeometry.CORNERS.map { Vec3f(it.x, 0.0f, it.y) }) {
            val uv = texture.transformUV(uv[it])
            add(place.u(uv.x))
            add(place.v(uv.y))
        }
        return draw(PackShaderFamilies.CELESTIAL, projection, model * body(size), color, vertices, 4, PackShape.QUADS, place.texture, phase * 4)
    }

    fun stars(projection: Mat4f, model: Mat4f, color: EnvColor) = draw(PackShaderFamilies.STARS, projection, model, color, stars, SkyGeometry.STARS.size * 4, PackShape.QUADS)

    fun end(projection: Mat4f, texture: Texture): Boolean {
        val end = texture.transformUV(Vec2f(1.0f, 1.0f))
        return draw(
            PackShaderFamilies.TEXTURED, projection, IDENTITY, EnvColor.WHITE, this.end, SkyGeometry.END_FACES.size * 4, PackShape.QUADS,
            PackTexture(texture.shaderId, width = end.x, height = end.y, repeat = true),
        )
    }

    fun occluder(projection: Mat4f, color: EnvColor, angles: Vec2f): Boolean {
        val program = programs(PackShaderFamilies.SKY_OCCLUDER.variants.first()) ?: return false
        frame.sky(projection, IDENTITY, color.copy(a = 1.0f))
        frame.fog()
        backend.set(PackBlock.SKY_OCCLUDER, UniformValue.pack(listOf(UniformValue.float(angles.x), UniformValue.float(angles.y))))
        return backend.shape(program, null, NONE, 3, PackShape.TRIANGLES)
    }

    /** [faces] from [faces][Companion.faces] at [offset] from the camera */
    fun clouds(faces: PackBytes, fancy: Boolean, color: EnvColor, offset: (camera: Vec3f) -> Vec3f): Boolean {
        val program = programs(PackShaderFamilies.CLOUDS.variants[if (fancy) 0 else 1]) ?: return false
        val offset = offset(frame.world())
        frame.fog()
        backend.set(PackBlock.CLOUDS, UniformValue.pack(listOf(color.vec4(), UniformValue.vec3(offset.x, offset.y, offset.z), CELL)))
        return backend.shape(program, null, NONE, faces.data.size / FACE_BYTES * 4, PackShape.QUADS, others = mapOf("CloudFaces" to faces))
    }

    /** The RGBA pixels of the lightmap for [inputs], block light to the right and sky light down, which all shaders of resource packs read from now on; they read the client's own light without */
    fun lightmap(inputs: LightTexture.Inputs?): ByteBuffer? {
        frame.light = null
        if (inputs == null) return null
        val program = programs(PackShaderFamilies.LIGHTMAPS.variants.first()) ?: return null
        frame.globals()
        backend.set(PackBlock.LIGHTMAP, lightmapInfo(inputs))
        return backend.pixels(program, LightLevel.LEVELS).also {
            frame.reset() // the camera of this frame is not there yet
            frame.light = it
        }
    }

    companion object {
        private val IDENTITY = Mat4f()
        private val NONE = IntArray(0)
        private const val CLEAR = 0x00FFFFFF
        private const val END_COLOR = 0x282828FF
        private const val FAN_VERTICES = 18
        private val CELL = UniformValue.vec3(CloudGrid.CELL.toFloat(), CloudGrid.THICKNESS, CloudGrid.CELL.toFloat())

        /** The pairs this draws */
        val FAMILIES = setOf(
            PackShaderFamilies.SKY, PackShaderFamilies.POSITION_COLOR, PackShaderFamilies.CELESTIAL, PackShaderFamilies.STARS, PackShaderFamilies.TEXTURED,
            PackShaderFamilies.SKY_OCCLUDER, PackShaderFamilies.CLOUDS, PackShaderFamilies.LIGHTMAPS,
        )

        private const val FACE_BYTES = 3
        private const val INSIDE = 1 shl 4
        private const val TOP_COLOR = 1 shl 5

        /** What a cell can be away from the middle one */
        const val MAX_CLOUD_RADIUS = 255

        private fun EnvColor.vec4() = UniformValue(UniformType.VEC4, doubleArrayOf(r.toDouble(), g.toDouble(), b.toDouble(), a.toDouble()))
        private fun EnvColor.vec3() = UniformValue.vec3(r, g, b)

        private fun body(size: Float): Mat4f = MMat4f().apply {
            this[0, 0] = size
            this[2, 2] = size
            this[1, 3] = SkyGeometry.CELESTIAL_HEIGHT
        }.unsafe

        fun lightmapInfo(inputs: LightTexture.Inputs): ByteBuffer = UniformValue.pack(listOf(
            UniformValue.float(inputs.skyFactor), UniformValue.float(inputs.blockFactor), UniformValue.float(inputs.nightVision), UniformValue.float(inputs.darknessScale),
            UniformValue.float(inputs.bossDarkening), UniformValue.float(inputs.brightness),
            inputs.blockTint.vec3(), inputs.skyColor.vec3(), inputs.ambient.vec3(), inputs.nightVisionColor.vec3(),
        ))

        /** The three bytes of a cloud face: half of the cell's place, then its direction, its flags and the odd parts of the place */
        fun face(x: Int, z: Int, face: CloudGrid.Face, inside: Boolean, top: Boolean) = byteArrayOf(
            (x shr 1).toByte(),
            (z shr 1).toByte(),
            (face.ordinal or (if (inside) INSIDE else 0) or (if (top) TOP_COLOR else 0) or ((z and 1) shl 6) or ((x and 1) shl 7)).toByte(),
        )

        /** The faces of all cells within [radius] of a cell of [texture], in drawing order; only the bottom ones unless [fancy] */
        fun faces(texture: CloudGrid.CloudTexture, cellX: Int, cellZ: Int, radius: Int, relation: CloudGrid.Relation, fancy: Boolean): PackBytes {
            val offsets = CloudGrid.offsets(radius)
            var bytes = ByteArray(1 shl 14)
            var size = 0
            fun add(face: ByteArray) {
                if (size + FACE_BYTES > bytes.size) bytes = bytes.copyOf(bytes.size * 2)
                face.copyInto(bytes, size)
                size += FACE_BYTES
            }
            for (index in 0 until offsets.size / 2) {
                val x = offsets[index * 2]
                val z = offsets[index * 2 + 1]
                val cell = texture[cellX + x, cellZ + z] ?: continue
                if (!fancy) {
                    add(face(x, z, CloudGrid.Face.BOTTOM, false, true))
                    continue
                }
                CloudGrid.faces(cell, x, z, relation) { face, inside -> add(face(x, z, face, inside, false)) }
            }
            return PackBytes(bytes.copyOf(size))
        }
    }
}
