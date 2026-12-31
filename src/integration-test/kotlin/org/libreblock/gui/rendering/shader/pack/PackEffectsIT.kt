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

package org.libreblock.gui.rendering.shader.pack

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBAColor.Companion.rgba
import org.libreblock.data.world.border.WorldBorder
import org.libreblock.gui.rendering.chunk.border.world.WorldBorderWall
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.renderer.beam.BeamDrawer
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.feature.beam.RaysFeature
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.shader.pack.PackBackendFake.Companion.packFrame
import org.libreblock.gui.rendering.shader.pack.model.PackPlace
import org.libreblock.gui.rendering.shader.pack.world.PackEffects
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.dummy.texture.DummyTexture
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlTextureData
import org.libreblock.gui.rendering.textures.atlas.AtlasSprite
import org.libreblock.gui.rendering.textures.atlas.SpriteMetadata
import org.libreblock.gui.rendering.textures.atlas.SpriteTransparency
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.testng.Assert.*
import org.testng.annotations.BeforeMethod
import org.testng.annotations.Test

/** What the shaders of a pack get for the effects in the world and before the eyes */
@Test(groups = ["rendering"])
class PackEffectsIT {
    private class Shape(val name: String, val vertices: IntArray, val count: Int, val shape: PackShape, val id: Int?, val batch: PackBatch, val others: Set<String>) {
        fun float(index: Int) = Float.fromBits(vertices[index])
        fun place(vertex: Int, ints: Int) = Vec3f(float(vertex * ints), float(vertex * ints + 1), float(vertex * ints + 2))
    }

    private class Backend : PackBackendFake() {
        val shapes = ArrayList<Shape>()
        var fails = false
        override fun shape(program: PackProgram, texture: PackSampled?, vertices: IntArray, count: Int, shape: PackShape, id: Int?, others: Map<String, PackSampled>) = (!fails).also { shapes += Shape((program as Program).name, vertices.copyOf(), count, shape, id, batch, others.keys) }
    }

    private val texture = GuiRenderTestUtil.create().context.textures.whiteTexture.texture
    private val context = EntityRendererTestUtil.createContext()
    private val backend = Backend()
    private var changed = true
    private val effects = PackEffects(backend, context.packFrame(backend)) { if (changed) PackBackendFake.Program(it) else null }
    private val camera get() = context.camera.matrix.position

    @BeforeMethod
    fun reset() {
        backend.shapes.clear()
        backend.stage = 0
        backend.fails = false
        changed = true
    }

    fun `vertices the client's own shader draws count in the world batch`() {
        backend.batch = PackBatch.SCREEN
        effects.skipWorld(16, PackShaderFamilies.BLOCK.stride)
        assertEquals(backend.batch, PackBatch.WORLD)
        assertEquals(backend.skipped, listOf(Triple(PackBatch.WORLD, 16, PackShaderFamilies.BLOCK.stride)))
    }

    fun `each side of the border has its own ids`() {
        val geometry = WorldBorderWall.Geometry(WorldBorder(), Vec3d(3.0, 64.0, 5.0), 128.0, 512.0f, 1.0f)
        assertTrue(effects.border(geometry, intArrayOf(WorldBorderWall.NORTH, WorldBorderWall.SOUTH, WorldBorderWall.EAST, WorldBorderWall.WEST), texture, Vec4f(1.0f, 1.0f, 1.0f, 1.0f), Vec3f.EMPTY, 0.5f))
        assertEquals(backend.shapes.map { it.id }, listOf(8, 0, 12, 4))
        assertEquals(backend.shapes[1].vertices.map { Float.fromBits(it) }, geometry.quad(WorldBorderWall.SOUTH).toList())
        assertTrue(backend.shapes.all { it.name == "world_border" && it.shape == PackShape.QUADS && it.count == 4 })
    }

    fun `each leash is a strip`() {
        val leashes = PackVertices(PackShaderFamilies.COLOR_LIGHT.stride, 2)
        for (index in 0 until 8) {
            leashes.add(index.toFloat(), 0.0f, 0.0f)
            leashes.add(index)
            leashes.add(-index)
        }
        backend.lit = false
        val effects = PackEffects(backend, context.packFrame(backend)) { PackBackendFake.Program(it) }
        assertTrue(effects.leash(leashes, 4)) // nothing else is drawn with the pack that would upload the lightmap
        assertEquals(backend.shapes.map { Triple(it.name, it.shape, it.count) }, List(2) { Triple("leash", PackShape.STRIP, 4) })
        assertEquals(backend.shapes[1].place(0, 5), Vec3f(4.0f, 0.0f, 0.0f) - camera)
        assertEquals(backend.shapes[1].vertices.slice(3..4), listOf(4, -4))
    }

    private fun quad() = FloatArray(4 * 6) { index -> if (index % 6 == 3) Float.fromBits(0x11223344) else index.toFloat() }

    fun `shadows have the vertices of entities`() {
        assertTrue(effects.shadows(listOf(quad(), quad()), texture))
        val shape = backend.shapes.single()
        assertEquals(shape.name, "entity_shadow")
        assertEquals(shape.count, 8)
        assertNull(shape.id)
        assertEquals(shape.place(1, 9), Vec3f(6.0f, 7.0f, 8.0f) - camera)
        assertEquals(shape.vertices[3], 0x44332211)
        assertEquals(shape.vertices[7], (15 shl 4) or (15 shl 20))
    }

    fun `cracks are turned to be counterclockwise`() {
        assertTrue(effects.crumbling(quad(), texture))
        val shape = backend.shapes.single()
        assertEquals(shape.name, "crumbling")
        assertEquals(List(4) { shape.place(it, 7).x + camera.x }, listOf(0.0f, 18.0f, 12.0f, 6.0f))
    }

    fun `both layers of a beam`() {
        val vertices = BlockEntityRenderLogic.beamSolid(0.0f, 10.0f, 1.0f, 0.2f, 0.0f)
        val position = Vec3f(1.0f, 2.0f, 3.0f)
        assertTrue(effects.beams(listOf(BeamDrawer.Beam(vertices, 0x20112233, position), BeamDrawer.Beam(vertices, 0x20445566, Vec3f.EMPTY)), texture, translucent = false))
        backend.stage = 3
        assertTrue(effects.beams(listOf(BeamDrawer.Beam(vertices, 0x20112233, position)), texture, translucent = true))
        assertEquals(backend.shapes.map { it.name }, listOf("beacon_beam__opaque", "oit_accumulate_beacon_beam__translucent"))
        val shape = backend.shapes.first()
        assertEquals(backend.shapes.map { it.count }, listOf(32, 16)) // beams next to each other are one draw
        assertEquals(shape.place(17, 7), Vec3f(vertices[1].x, vertices[1].y, vertices[1].z) - camera)
        assertEquals(shape.vertices[16 * 7 + 3], 0x20665544)
        assertEquals(shape.place(1, 7), Vec3f(vertices[1].x, vertices[1].y, vertices[1].z) + position - camera)
        assertEquals(shape.vertices[3], 0x20332211)
        assertEquals(shape.float(4), 1.0f)
    }

    fun `lightning is made of quads and rays of triangles`() {
        val quad = listOf(Vec3f(0.0f, 0.0f, 0.0f), Vec3f(0.0f, 1.0f, 0.0f), Vec3f(1.0f, 1.0f, 0.0f), Vec3f(1.0f, 0.0f, 0.0f))
        assertTrue(effects.lightning(listOf(quad, quad), Vec3f(5.0f, 0.0f, 0.0f), 0x11223344.rgba()))
        assertTrue(effects.rays(List(6) { RaysFeature.Vertex(Vec3f(it.toFloat(), 0.0f, 0.0f), 0x44112233) }))
        val (bolt, rays) = backend.shapes
        assertEquals(Triple(bolt.name, bolt.shape, bolt.count), Triple("additive_visual_effect__quads", PackShape.QUADS, 8))
        assertEquals(bolt.place(2, 4), Vec3f(6.0f, 1.0f, 0.0f) - camera)
        assertEquals(Triple(rays.name, rays.shape, rays.count), Triple("additive_visual_effect__triangles", PackShape.TRIANGLES, 6))
        assertEquals(rays.vertices[3], 0x44332211)
        assertEquals(bolt.vertices[3], 0x44332211)
    }

    fun `the faces of a portal and a gateway`() {
        assertTrue(effects.portal(setOf(Directions.UP), Mat4f(), false, texture, texture, null))
        assertTrue(effects.portal(BlockEntityRenderLogic.END_CUBE_FACES.keys, Mat4f(), true, texture, texture, Mat4f()))
        val (portal, gateway) = backend.shapes
        assertEquals(listOf(portal.name, gateway.name), listOf("end_portal", "end_gateway"))
        assertEquals(listOf(portal.count, gateway.count), listOf(4, 24))
        assertEquals(portal.place(0, 3), Vec3f(0.0f, 1.0f, 0.0f) - camera)
        assertEquals(portal.others, setOf("Sampler1"))
        assertEquals(listOf(portal.batch, gateway.batch), listOf(PackBatch.WORLD, PackBatch.HAND))
    }

    fun `effects before the eyes start at the bottom left`() {
        val white = RGBAColor(255, 255, 255, 255)
        assertTrue(effects.screen(Mat4f(), PackPlace.repeated(texture), PackEffects.SCREEN, floatArrayOf(1.0f, 1.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f, 0.0f), white))
        assertTrue(effects.fire(Mat4f(), PackPlace.repeated(texture), white))
        val (screen, fire) = backend.shapes
        assertEquals(List(4) { screen.place(it, 6) }, listOf(Vec3f(-1.0f, -1.0f, -0.5f), Vec3f(1.0f, -1.0f, -0.5f), Vec3f(1.0f, 1.0f, -0.5f), Vec3f(-1.0f, 1.0f, -0.5f)))
        assertEquals(listOf(screen.name, fire.name), List(2) { "screen_effect" })
        assertEquals(listOf(screen.batch, fire.batch), List(2) { PackBatch.SCREEN })
        assertEquals(fire.count, 8)
        for (start in listOf(0, 4)) {
            assertTrue(fire.place(start, 6).x < fire.place(start + 1, 6).x)
            assertTrue(fire.place(start + 1, 6).y < fire.place(start + 2, 6).y)
            assertTrue(fire.float(start * 6 + 3) > fire.float((start + 1) * 6 + 3))
        }
    }

    /** A sprite with a border of 2 pixels in an atlas of 64, whose texture is a quarter of the layer it is in */
    private fun sprite() = DummyTexture().apply {
        val sprite = AtlasSprite(minecraft("block/fire_1"), minecraft("block/fire_1"), 16, 16, 32, 16, 2, 64, 128, SpriteMetadata.DEFAULT, SpriteTransparency.OPAQUE, null, arrayOf(RGBA8Buffer(Vec2i(32, 16))))
        this::sprite.forceSet(sprite)
        this.atlas = TextureAtlasType.BLOCKS
        renderData = OpenGlTextureData(5, 3, Vec2f(0.5f, 0.25f))
    }

    fun `effects before the eyes read the whole sprite and not its border`() {
        val white = RGBAColor(255, 255, 255, 255)
        val texture = sprite()
        val sprite = texture.sprite!!
        assertTrue(effects.fire(Mat4f(), PackPlace.whole(texture), white))
        assertTrue(effects.screen(Mat4f(), PackPlace.whole(texture), PackEffects.SCREEN, floatArrayOf(0.25f, 1.0f, 0.5f, 1.0f, 0.5f, 0.0f, 0.25f, 0.0f), white))
        val (fire, wall) = backend.shapes
        fun Shape.range(ints: Int) = List(count) { float(it * 6 + ints) }.let { it.min() to it.max() }
        assertEquals(fire.range(3), sprite.u0 to sprite.u1)
        assertEquals(fire.range(4), sprite.v0 to sprite.v1)
        assertEquals(wall.range(3), sprite.u0 + (sprite.u1 - sprite.u0) * 0.25f to sprite.u0 + (sprite.u1 - sprite.u0) * 0.5f)
        assertEquals(wall.range(4), sprite.v0 to sprite.v1)
    }

    fun `after a first draw that fails the client draws everything`() {
        backend.fails = true
        val geometry = WorldBorderWall.Geometry(WorldBorder(), Vec3d(3.0, 64.0, 5.0), 128.0, 512.0f, 1.0f)
        assertFalse(effects.border(geometry, intArrayOf(WorldBorderWall.NORTH, WorldBorderWall.SOUTH), texture, Vec4f(1.0f, 1.0f, 1.0f, 1.0f), Vec3f.EMPTY, 0.5f))
        assertFalse(effects.leash(PackVertices(PackShaderFamilies.COLOR_LIGHT.stride, 2).apply { repeat(8) { add(0.0f, 0.0f, 0.0f); add(0); add(0) } }, 4))
        assertEquals(backend.shapes.map { it.name }, listOf("world_border", "leash"))
    }

    fun `nothing is drawn without a program`() {
        changed = false
        assertFalse(effects.shadows(listOf(quad()), texture))
        assertFalse(effects.crumbling(quad(), texture))
        assertFalse(effects.rays(emptyList()))
        assertFalse(effects.portal(setOf(Directions.UP), Mat4f(), false, texture, texture, null))
        assertFalse(effects.fire(Mat4f(), PackPlace.repeated(texture), RGBAColor(255, 255, 255, 255)))
        assertTrue(backend.shapes.isEmpty())
    }
}
