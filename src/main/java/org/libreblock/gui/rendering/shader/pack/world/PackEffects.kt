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
import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.libreblock.data.direction.Directions
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.environment.EnvColor
import org.libreblock.gui.rendering.chunk.border.world.WorldBorderWall
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.renderer.beam.BeamDrawer
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.entities.feature.beam.RaysFeature
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.shader.pack.*
import org.libreblock.gui.rendering.shader.pack.PackShaderFamilies.staged
import org.libreblock.gui.rendering.shader.pack.model.PackPlace
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.texture.Texture

/**
 * Draws the world border, leashes, beams, shadows, cracks, lightning, portals and what is before the eyes with the shaders of a resource pack. The render state is set by whoever draws.
 * Everything returns false for a pair that no selected pack changes; nothing is drawn then and the client uses its own shader.
 */
class PackEffects(private val backend: PackShaderBackend, private val frame: PackFrame, private val programs: (PackShaderVariant) -> PackProgram?) {
    private val block = PackVertices(PackShaderFamilies.BLOCK.stride)
    private val entity = PackVertices(PackShaderFamilies.ENTITY.stride)
    private val color = PackVertices(PackShaderFamilies.COLOR.stride)
    private val plain = PackVertices(PackShaderFamilies.PLAIN.stride, 6)
    private val textured = PackVertices(PackShaderFamilies.TEXTURE_COLOR.stride, 2)

    private fun program(variants: List<PackShaderVariant>) = variants.getOrNull(backend.stage)?.let(programs)

    private fun world() = frame.world().also { frame.fog() }

    private fun PackVertices.draw(program: PackProgram, texture: PackSampled?, shape: PackShape = PackShape.QUADS, count: Int = quads * 4) = count == 0 || backend.shape(program, texture, data, count, shape, id = null)

    /** Counts the [vertices] of [stride] bytes that the client's own shader draws in the world batch instead */
    fun skipWorld(vertices: Int, stride: Int) = skip(PackBatch.WORLD, vertices, stride)

    /** Counts the [vertices] of [stride] bytes that the client's own shader draws in the hand batch instead */
    fun skipHand(vertices: Int, stride: Int) = skip(PackBatch.HAND, vertices, stride)

    /** Counts the [vertices] of [stride] bytes that the client's own shader draws in the screen effects batch instead */
    fun skipScreen(vertices: Int, stride: Int) = skip(PackBatch.SCREEN, vertices, stride)

    private fun skip(batch: PackBatch, vertices: Int, stride: Int) {
        backend.batch = batch
        backend.skip(vertices, stride)
    }

    /** The [sides] of the wall [geometry] at [offset] in the space of the camera, whose texture has moved by [scroll] */
    fun border(geometry: WorldBorderWall.Geometry, sides: IntArray, texture: Texture, tint: Vec4f, offset: Vec3f, scroll: Float): Boolean {
        val program = program(BORDER) ?: return false
        val place = PackPlace.repeated(texture)
        if (!backend.ready(program, place.texture)) return false
        val moved = MMat4f().apply {
            this[0, 3] = scroll
            this[1, 3] = scroll
        }.unsafe
        frame.border(moved, EnvColor(tint.x, tint.y, tint.z, tint.w)) { camera -> offset - camera }
        return sides.asIterable().drawn { side ->
            val vertices = IntArray(4 * 5).also { data -> geometry.quad(side).forEachIndexed { index, value -> data[index] = value.toRawBits() } }
            backend.shape(program, place.texture, vertices, 4, PackShape.QUADS, id = side * 4)
        }
    }

    /** The strips of [count] vertices each that [leashes] has, in the space of the camera's offset */
    fun leash(leashes: PackVertices, count: Int): Boolean {
        val program = program(LEASH) ?: return false
        val camera = world()
        frame.lightmap()
        if (!backend.ready(program, null)) return false
        val ints = leashes.stride / Int.SIZE_BYTES
        return (0 until leashes.quads * 4 step count).drawn { first ->
            val vertices = leashes.data.copyOfRange(first * ints, (first + count) * ints)
            move(vertices, ints, camera)
            backend.shape(program, null, vertices, count, PackShape.STRIP, id = null)
        }
    }

    /** The quads of [shadows], each vertex as its place, colour and texture coordinates */
    fun shadows(shadows: List<FloatArray>, texture: Texture): Boolean {
        val program = program(SHADOW) ?: return false
        val place = PackPlace.of(texture)
        val camera = frame.layered(SHADOW_LAYER)
        frame.fog()
        entity.clear()
        for (data in shadows) {
            entity.ensure(data.size / (4 * FLOATS))
            for (start in data.indices step FLOATS) {
                entity.vertex(data, start, camera, place)
                entity.add(OverlayTexture.NO_OVERLAY)
                entity.add(BRIGHT)
                entity.add(UP)
            }
        }
        return entity.draw(program, place.texture)
    }

    /** The clockwise quads of [cracks], each vertex as its place, colour and texture coordinates */
    fun crumbling(cracks: FloatArray, texture: ShaderTexture): Boolean {
        val program = program(CRUMBLING) ?: return false
        val end = texture.transformUV(Vec2f(1.0f, 1.0f))
        val camera = world()
        block.clear()
        block.ensure(cracks.size / (4 * FLOATS))
        for (quad in cracks.indices step 4 * FLOATS) for (corner in COUNTERCLOCKWISE) {
            block.vertex(cracks, quad + corner * FLOATS, camera, null)
            block.add(BRIGHT)
        }
        return block.draw(program, PackTexture(texture.shaderId, width = end.x, height = end.y, repeat = true))
    }

    /** Draws [beams] of one [texture] together */
    fun beams(beams: List<BeamDrawer.Beam>, texture: Texture, translucent: Boolean): Boolean {
        val program = program(if (translucent) GLOW else BEAM) ?: return false
        val place = PackPlace.repeated(texture)
        val camera = world()
        block.clear()
        for (beam in beams) {
            val origin = beam.origin - camera
            block.ensure(beam.vertices.size / 4)
            for (vertex in beam.vertices) {
                block.add(origin.x + vertex.x, origin.y + vertex.y, origin.z + vertex.z)
                block.add(PackVertices.color(rgba(beam.argb)))
                block.add(vertex.u)
                block.add(vertex.v)
                block.add(BRIGHT)
            }
        }
        return block.draw(program, place.texture)
    }

    /** The [quads] of a bolt at [position] in the space of the camera's offset */
    fun lightning(quads: List<List<Vec3f>>, position: Vec3f, color: RGBAColor): Boolean {
        val program = program(LIGHTNING) ?: return false
        val origin = position - world()
        this.color.clear()
        this.color.ensure(quads.size)
        for (quad in quads) for (corner in quad) {
            this.color.add(origin.x + corner.x, origin.y + corner.y, origin.z + corner.z)
            this.color.add(PackVertices.color(color.rgba))
        }
        return this.color.draw(program, null)
    }

    /** The rays of a dying dragon, triangles */
    fun rays(vertices: List<RaysFeature.Vertex>): Boolean {
        val program = program(RAYS) ?: return false
        val camera = world()
        color.clear()
        color.ensure((vertices.size + 3) / 4)
        for (vertex in vertices) {
            color.add(vertex.position.x - camera.x, vertex.position.y - camera.y, vertex.position.z - camera.z)
            color.add(PackVertices.color(rgba(vertex.color)))
        }
        return color.draw(program, null, PackShape.TRIANGLES, vertices.size)
    }

    /** The [faces] of a portal cube posed by [matrix]; [hand] is the projection and view of the first-person pass if it is there */
    fun portal(faces: Set<Directions>, matrix: Mat4f, gateway: Boolean, sky: Texture, portal: Texture, hand: Mat4f?): Boolean {
        if (backend.stage != 0) return false
        val program = programs(PackShaderFamilies.PORTAL.variants[if (gateway) 1 else 0]) ?: return false
        val camera = frame.world(hand)
        frame.fog()
        plain.clear()
        plain.ensure(faces.size)
        for ((direction, corners) in BlockEntityRenderLogic.END_CUBE_FACES) {
            if (direction !in faces) continue
            for (corner in corners.indices step 3) {
                val place = matrix * Vec4f(corners[corner], corners[corner + 1], corners[corner + 2], 1.0f)
                plain.add(place.x - camera.x, place.y - camera.y, place.z - camera.z)
            }
        }
        return backend.shape(program, PackPlace.repeated(sky).texture, plain.data, plain.quads * 4, PackShape.QUADS, id = null, others = mapOf(PORTAL to PackPlace.repeated(portal).texture))
    }

    private fun PackVertices.corners(corners: List<FloatArray>, uv: FloatArray, place: PackPlace, color: RGBAColor) {
        for ((index, corner) in corners.withIndex()) {
            add(corner[0], corner[1], corner[2])
            add(place.u(uv[index * 2]))
            add(place.v(uv[index * 2 + 1]))
            add(PackVertices.color(color.rgba))
        }
    }

    private fun screen(projection: Mat4f, place: PackPlace, add: PackVertices.() -> Unit): Boolean {
        if (backend.stage != 0) return false
        val program = programs(EFFECT) ?: return false
        frame.screen(projection)
        textured.clear()
        textured.add()
        return textured.draw(program, place.texture)
    }

    /** The quad of [corners] with their texture coordinates [uv] before the eyes, seen with the [projection] of the hand */
    fun screen(projection: Mat4f, place: PackPlace, corners: List<FloatArray>, uv: FloatArray, color: RGBAColor) = screen(projection, place) { corners(corners, uv, place, color) }

    /** The flames on both sides of the view */
    fun fire(projection: Mat4f, place: PackPlace, color: RGBAColor) = screen(projection, place) {
        for (side in floatArrayOf(1.0f, -1.0f)) {
            val (bottomLeft, topLeft, topRight, bottomRight) = HudSpec.fireQuad(side)
            corners(listOf(bottomLeft, bottomRight, topRight, topLeft), FIRE, place, color)
        }
    }

    companion object {
        /** The floats of a vertex of shadows and cracks */
        private const val FLOATS = 6
        private const val PORTAL = "Sampler1"
        private const val SHADOW_LAYER = 1.0f
        private val BRIGHT = PackFrame.light(LightLevel.MAX)
        private val UP = PackVertices.normal(0.0f, 1.0f, 0.0f)
        private val COUNTERCLOCKWISE = intArrayOf(0, 3, 2, 1)

        /** The corners of a quad over the whole view: bottom left, bottom right, top right, top left */
        val SCREEN = listOf(floatArrayOf(-1.0f, -1.0f, -0.5f), floatArrayOf(1.0f, -1.0f, -0.5f), floatArrayOf(1.0f, 1.0f, -0.5f), floatArrayOf(-1.0f, 1.0f, -0.5f))
        private val FIRE = floatArrayOf(1.0f, 1.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f, 0.0f)

        private val BORDER = PackShaderFamilies.WORLD_BORDER.staged("world_border")
        private val LEASH = PackShaderFamilies.LEASH.staged("leash")
        private val SHADOW = PackShaderFamilies.SHADOW.staged("entity_shadow")
        private val CRUMBLING = PackShaderFamilies.CRUMBLING.staged("crumbling")
        private val BEAM = PackShaderFamilies.BEAM.staged("beacon_beam__opaque")
        private val GLOW = PackShaderFamilies.BEAM.staged("beacon_beam__translucent")
        private val LIGHTNING = PackShaderFamilies.LIGHTNING.staged("additive_visual_effect__quads")
        private val RAYS = PackShaderFamilies.LIGHTNING.staged("additive_visual_effect__triangles")
        private val EFFECT = PackShaderFamilies.TEXTURED.variants.first { it.name == "screen_effect" }

        /** The pairs this draws */
        val FAMILIES = setOf(
            PackShaderFamilies.WORLD_BORDER, PackShaderFamilies.LEASH, PackShaderFamilies.SHADOW, PackShaderFamilies.CRUMBLING, PackShaderFamilies.BEAM,
            PackShaderFamilies.LIGHTNING, PackShaderFamilies.PORTAL, PackShaderFamilies.TEXTURED,
        )

        private fun rgba(argb: Int) = (argb shl 8) or (argb ushr 24)

        /** Moves [vertices] of [ints] numbers each into the space of the [camera] */
        private fun move(vertices: IntArray, ints: Int, camera: Vec3f) {
            for (start in vertices.indices step ints) {
                vertices[start] = (Float.fromBits(vertices[start]) - camera.x).toRawBits()
                vertices[start + 1] = (Float.fromBits(vertices[start + 1]) - camera.y).toRawBits()
                vertices[start + 2] = (Float.fromBits(vertices[start + 2]) - camera.z).toRawBits()
            }
        }

        private fun PackVertices.vertex(data: FloatArray, start: Int, camera: Vec3f, place: PackPlace?) {
            add(data[start] - camera.x, data[start + 1] - camera.y, data[start + 2] - camera.z)
            add(PackVertices.color(data[start + 3].toRawBits()))
            add(data[start + 4].let { place?.u(it) ?: it })
            add(data[start + 5].let { place?.v(it) ?: it })
        }
    }
}
