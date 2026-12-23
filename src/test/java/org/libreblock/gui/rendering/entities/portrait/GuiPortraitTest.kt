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

package org.libreblock.gui.rendering.entities.portrait

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.entities.player.SkinParts
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelEmitter
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.portrait.GuiPortrait.rotateX
import org.libreblock.gui.rendering.entities.portrait.GuiPortrait.rotateZ
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerModelMeshBuilder
import org.libreblock.gui.rendering.glint.ItemGlint
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerFormulas
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GuiBlend
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.base.texture.TextureSampler
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.base.texture.shader.TextureSurface
import org.libreblock.gui.rendering.system.base.texture.texture.VisibleTexels
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import java.lang.reflect.Proxy
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** GUI entity portraits: inventory/containers follow rule vectors and Smithing, rendering/shaders-core 21 and rendering/entity-light-shadows A13.2. */
class GuiPortraitTest {

    private fun point(matrix: Mat4f, x: Float, y: Float, z: Float) = CodeModelEmitter.transform(matrix, x, y, z)

    @Test
    fun `hurt overlay mixes like the entity shader`() {
        // rendering/shaders-core 23: mix((1, 0, 0), (0.2, 0.6, 0.8), 178/255) = (0.44157, 0.41882, 0.55843)
        val (base, added) = GuiPortrait.overlay(0xFF3399CC.toInt(), 1.0f, OverlayTexture.pack(0.0f, true))
        val expected = floatArrayOf(0.44157f, 0.41882f, 0.55843f)
        for ((index, shift) in intArrayOf(16, 8, 0).withIndex()) {
            assertEquals(expected[index], (((base shr shift) and 0xFF) + ((added!! shr shift) and 0xFF)) / 255.0f, 0.008f)
        }
        assertEquals(0xFF, base ushr 24)
        assertEquals(0, added!! and 0xFFFF)
        // the added red is shaded with the quad: 77/255 × 0.5
        assertEquals(38.5f, ((GuiPortrait.overlay(-1, 0.5f, OverlayTexture.pack(0.0f, true)).second!! shr 16) and 0xFF).toFloat(), 1.0f)
        val (plain, none) = GuiPortrait.overlay(0xFF3399CC.toInt(), 1.0f, OverlayTexture.NO_OVERLAY)
        assertEquals(0xFF3399CC.toInt(), plain)
        assertNull(none)
    }

    @Test
    fun `follow placement matches the spec vectors`() {
        val up = ContainerFormulas.follow(26, 8, 75, 78, 30.0f, 0.0625f, 1.8f, 1.62f, 50, -17)
        val matrix = GuiPortrait.follow(26, 8, 75, 78, 30.0f, 0.9625f, -up[2])
        val top = point(matrix, 0.0f, 1.8f, 0.0f)
        assertEquals(50.5f, top.x, 1e-4f)
        assertEquals(19.909f, top.y, 0.002f)
        assertEquals(-14.682f, top.z, 0.002f)
        val feet = point(matrix, 0.0f, 0.0f, 0.0f)
        assertEquals(71.875f, feet.y, 1e-4f)
        assertEquals(0.0f, feet.z, 1e-4f)
        val down = ContainerFormulas.follow(26, 8, 75, 78, 30.0f, 0.0625f, 1.8f, 1.62f, 50, 63)
        assertEquals(14.557f, point(GuiPortrait.follow(26, 8, 75, 78, 30.0f, 0.9625f, -down[2]), 0.0f, 1.8f, 0.0f).z, 0.002f)
        for (p in listOf(Vec3f(0.3f, 1.2f, -0.4f), Vec3f(-0.5f, 0.1f, 0.25f))) {
            val expected = ContainerFormulas.modelPoint(26, 8, 75, 78, 30.0f, 0.0625f, 1.8f, -up[2], p.x, p.y, p.z)
            val actual = point(matrix, p.x, p.y, p.z)
            assertEquals(expected[0], actual.x, 1e-3f)
            assertEquals(expected[1], actual.y, 1e-3f)
            assertEquals(expected[2], actual.z, 1e-3f)
        }
    }

    @Test
    fun `the front faces the viewer and points to its right appear on the left`() {
        val matrix = GuiPortrait.follow(73, 6, 105, 49, 20.0f, 0.9625f, 0.0f)
        assertTrue(point(matrix, 0.0f, 1.0f, -0.25f).z > point(matrix, 0.0f, 1.0f, 0.25f).z)
        assertEquals(89.0f - 20.0f, point(matrix, 1.0f, 0.0f, 0.0f).x, 1e-4f)
    }

    @Test
    fun `smithing stand stands on the rectangle centre plus one block with its top toward the viewer`() {
        val matrix = GuiPortrait.place(121, 20, 161, 80, 25.0f, 1.0f) {
            rotateX(25.0f)
            rotateZ(180.0f)
        }
        val feet = point(matrix, 0.0f, 0.0f, 0.0f)
        assertEquals(141.0f, feet.x, 1e-4f)
        assertEquals(75.0f, feet.y, 1e-4f)
        val top = point(matrix, 0.0f, 1.975f, 0.0f)
        assertEquals(50.0f + 25.0f * (1.0f - 1.975f * kotlin.math.cos(Math.toRadians(25.0)).toFloat()), top.y, 1e-3f)
        assertTrue(top.z > 0.0f)
        assertTrue(top.y > 20.0f)
    }

    @Test
    fun `entity in UI lighting`() {
        val front = 1.0f / sqrt(0.04f + 1.0f + 1.0f)
        assertEquals(0.6f * front + 0.4f, GuiPortrait.diffuse(Vec3f(0.0f, 0.0f, 1.0f)), 1e-5f)
        assertEquals(1.0f, GuiPortrait.diffuse(Vec3f(0.0f, -1.0f, 0.0f)), 1e-5f)
        assertEquals(0.4f, GuiPortrait.diffuse(Vec3f(0.0f, 1.0f, 0.0f)), 1e-5f)
    }

    @Test
    fun `two-sided faces are lit from the side facing the viewer`() {
        val matrix = GuiPortrait.follow(26, 8, 75, 78, 30.0f, 0.9625f, 0.0f)
        val back = EntityPortrait.Quad(floatArrayOf(-0.5f, 0.0f, 0.0f, 0.5f, 0.0f, 0.0f, 0.5f, 1.0f, 0.0f, -0.5f, 1.0f, 0.0f), PackedUVArray(), TEXTURE, -1)
        val front = EntityPortrait.Quad(floatArrayOf(-0.5f, 1.0f, 0.0f, 0.5f, 1.0f, 0.0f, 0.5f, 0.0f, 0.0f, -0.5f, 0.0f, 0.0f), PackedUVArray(), TEXTURE, -1)
        assertEquals(1.0f, GuiPortrait.normal(matrix, back)!!.z, 1e-5f)
        assertEquals(1.0f, GuiPortrait.normal(matrix, front)!!.z, 1e-5f)
        val flame = EntityPortrait.Quad(back.positions, PackedUVArray(), TEXTURE, -1, normal = Vec3f(0.0f, 1.0f, 0.0f))
        assertEquals(-1.0f, GuiPortrait.normal(matrix, flame)!!.y, 1e-5f)
        val hidden = EntityPortrait.Quad(FloatArray(12), PackedUVArray(), TEXTURE, -1)
        assertNull(GuiPortrait.normal(matrix, hidden))
    }

    @Test
    fun `portrait pose replaces the extracted angles and draws at scale 1`() {
        val state = LivingRenderState().apply { scale = 2.0f; height = 3.6f }
        state.portrait(EntityPortrait.Pose(195.8322f, 15.8322f, -0.1375f))
        assertEquals(195.8322f, state.bodyRotation)
        assertEquals(15.8322f, state.headYaw)
        assertEquals(-0.1375f, state.headPitch)
        assertEquals(1.0f, state.scale)
        assertEquals(1.8f, state.height)
        val flying = LivingRenderState().apply { fallFlying = true }
        flying.portrait(EntityPortrait.Pose(180.0f, 0.0f, -15.0f))
        assertEquals(0.0f, flying.headPitch)
    }

    @Test
    fun `faces without a visible texel are left out`() {
        val image = RGBA8Buffer(Vec2i(64, 64)).apply { for (y in 0 until 64) for (x in 0 until 64) setRGBA(x, y, 255, 255, 255, if (x < 32) 255 else 0) }
        fun texture(image: RGBA8Buffer?, sampler: TextureSampler = TextureSampler.SPRITE) = object : DynamicTexture("skin") {
            override val shaderId = 0
        }.apply { visible = image?.let(VisibleTexels::of); this.sampler = sampler }
        fun uv(x0: Float, x1: Float) = PackedUVArray().apply { for (vertex in 0 until 4) this[vertex] = PackedUV(if (vertex < 2) x0 else x1, if (vertex % 3 == 0) 0.0f else 0.5f) }
        assertTrue(EntityPortrait.blank(texture(image), uv(0.5f, 1.0f)))
        assertFalse(EntityPortrait.blank(texture(image), uv(0.25f, 0.75f)))
        assertFalse(EntityPortrait.blank(texture(image, TextureSampler(linear = true)), uv(0.5f, 1.0f)))
        assertFalse(EntityPortrait.blank(texture(null), uv(0.5f, 1.0f)))
        assertFalse(EntityPortrait.blank(TEXTURE, uv(0.5f, 1.0f)))

        fun opaque(texture: ShaderTexture, uv: PackedUVArray) = EntityPortrait.opaque(EntityPortrait.Quad(FloatArray(12), uv, texture, -1))
        val blended = TextureSurface.BLENDED.texture(texture(image))
        assertTrue(EntityPortrait.blank(blended, uv(0.5f, 1.0f)))
        assertTrue(opaque(blended, uv(0.0f, 0.5f)))
        assertFalse(opaque(blended, uv(0.25f, 0.75f)))
        val solid = TextureSurface.OPAQUE.texture(texture(image))
        assertFalse(EntityPortrait.blank(solid, uv(0.5f, 1.0f)))
        assertTrue(opaque(solid, uv(0.5f, 1.0f)))
    }

    @Test
    fun `avatar render parts and their textures`() {
        val hat = PlayerModelMeshBuilder.part("root.head.hat")
        assertEquals(SkinParts.HAT.ordinal + 1, hat)
        assertFalse(PlayerModelMeshBuilder.shown(hat, 0))
        assertTrue(PlayerModelMeshBuilder.shown(hat, SkinParts.HAT.bitmask))
        assertEquals(0, PlayerModelMeshBuilder.part("root.head"))
        assertTrue(PlayerModelMeshBuilder.shown(0, 0))
        assertEquals(PlayerModelMeshBuilder.BASE, PlayerModelMeshBuilder.part("root.body"))
        assertTrue(PlayerModelMeshBuilder.cape(PlayerModelMeshBuilder.part("root.body.cape")))
        assertTrue(PlayerModelMeshBuilder.cape(PlayerModelMeshBuilder.part("root.left_wing")))
        assertFalse(PlayerModelMeshBuilder.cape(PlayerModelMeshBuilder.part("root.right_arm.right_sleeve")))
    }

    @Test
    fun `the trimmed armor glint pass adds its glint over the quads drawn before it`() {
        val calls = ArrayList<Array<Any?>>()
        val consumer = Proxy.newProxyInstance(GuiVertexConsumer::class.java.classLoader, arrayOf(GuiVertexConsumer::class.java)) { _, method, args ->
            if (method.name.startsWith("addQuad") && args?.size == 6) calls += args
            null
        } as GuiVertexConsumer
        val positions = floatArrayOf(-0.5f, 1.0f, 0.0f, 0.5f, 1.0f, 0.0f, 0.5f, 0.0f, 0.0f, -0.5f, 0.0f, 0.0f)
        val glint = ItemGlint.STANDARD or ItemGlint.ARMOR or ItemGlint.OVERLAY
        val layer = EntityPortrait.Quad(positions, PackedUVArray(), IDENTIFIED, -1)
        val pass = EntityPortrait.Quad(positions, PackedUVArray(), IDENTIFIED, -1, glint, pass = true)
        GuiPortrait.draw(listOf(layer, pass), GuiPortrait.follow(0, 0, 100, 100, 30.0f, 0.9f, 0.0f), 0, 0, 100, 100, Vec2f(0.0f, 0.0f), 1.0f, consumer, null)
        assertEquals(2, calls.size)
        assertEquals(0, (calls[0][4] as GUIVertexOptions?)?.glint ?: 0)
        val texture = calls[1][2] as ShaderTexture
        assertEquals(GuiBlend.ADD, GuiBlend.of(texture.shaderId))
        assertTrue(texture.shaderId and ShaderTextureIds.FLAT != 0)
        assertEquals(RGBAColor(0xFF, 0xFF, 0xFF, 0xFF).rgba, calls[1][3])
        assertEquals(glint, (calls[1][4] as GUIVertexOptions).glint)
    }

    /** The colours of the quads covering ([x], [y]), in draw order. */
    private fun covering(quads: List<EntityPortrait.Quad>, x: Float, y: Float, offset: Vec2f = Vec2f.EMPTY): List<Int> {
        val calls = ArrayList<Pair<FloatArray, RGBAColor>>()
        val consumer = Proxy.newProxyInstance(GuiVertexConsumer::class.java.classLoader, arrayOf(GuiVertexConsumer::class.java)) { _, method, args ->
            if (method.name.startsWith("addQuad") && args?.size == 6) calls += (args[0] as FloatArray).copyOf() to RGBAColor(args[3] as Int)
            null
        } as GuiVertexConsumer
        GuiPortrait.draw(quads, MMat4f().unsafe, 0, 0, 10, 10, offset, 1.0f, consumer, null)
        return calls.filter { (positions, _) ->
            val sides = List(4) { vertex ->
                val next = (vertex + 1) % 4
                val ax = positions[vertex * 2]; val ay = positions[vertex * 2 + 1]
                (positions[next * 2] - ax) * (offset.y + y - ay) - (positions[next * 2 + 1] - ay) * (offset.x + x - ax)
            }
            sides.all { it >= 0.0f } || sides.all { it <= 0.0f }
        }.map { it.second.argb and 0xFFFFFF }
    }

    @Test
    fun `every portrait pixel shows the nearest face, not the nearest average`() {
        val sloped = EntityPortrait.Quad(floatArrayOf(0.0f, 0.0f, -8.0f, 10.0f, 0.0f, 12.0f, 10.0f, 10.0f, 12.0f, 0.0f, 10.0f, -8.0f), PackedUVArray(), IDENTIFIED, 0xFF0000FF.toInt(), text = EntityPortrait.Text.DEPTH_TESTED)
        val flat = EntityPortrait.Quad(floatArrayOf(0.0f, 0.0f, 0.0f, 10.0f, 0.0f, 0.0f, 10.0f, 10.0f, 0.0f, 0.0f, 10.0f, 0.0f), PackedUVArray(), IDENTIFIED, 0xFF00FF00.toInt(), text = EntityPortrait.Text.DEPTH_TESTED)
        val tag = EntityPortrait.Quad(floatArrayOf(0.0f, 0.0f, -20.0f, 10.0f, 0.0f, -20.0f, 10.0f, 10.0f, -20.0f, 0.0f, 10.0f, -20.0f), PackedUVArray(), IDENTIFIED, 0xFFFF0000.toInt(), text = EntityPortrait.Text.SEE_THROUGH)
        for (quads in listOf(listOf(sloped, flat, tag), listOf(tag, flat, sloped))) for (offset in listOf(Vec2f.EMPTY, Vec2f(1900.0f, 1000.0f))) {
            assertEquals(listOf(0x0000FF, 0x00FF00, 0xFF0000), covering(quads, 1.0f, 4.7f, offset))
            assertEquals(listOf(0x00FF00, 0x0000FF, 0xFF0000), covering(quads, 9.0f, 4.7f, offset))
        }
    }

    @Test
    fun `split glinted quads interpolate their glint uv`() {
        val calls = ArrayList<Pair<FloatArray, FloatArray>>()
        val consumer = Proxy.newProxyInstance(GuiVertexConsumer::class.java.classLoader, arrayOf(GuiVertexConsumer::class.java)) { _, method, args ->
            if (method.name.startsWith("addQuad") && args?.size == 6 && args[5] != null) {
                calls += (args[0] as FloatArray).copyOf() to (args[5] as FloatArray).copyOf()
            }
            null
        } as GuiVertexConsumer
        val root = EntityPortrait.Quad(
            floatArrayOf(0.0f, 0.0f, 0.0f, 4.0f, 0.0f, 0.0f, 4.0f, 4.0f, 0.0f, 0.0f, 4.0f, 0.0f),
            PackedUVArray(), IDENTIFIED, -1,
        )
        val crossing = EntityPortrait.Quad(
            floatArrayOf(1.0f, 1.0f, -1.0f, 3.0f, 1.0f, -1.0f, 3.0f, 3.0f, 1.0f, 1.0f, 3.0f, 1.0f),
            PackedUVArray(), IDENTIFIED, -1,
            glintUV = floatArrayOf(0.0f, 0.0f, 1.0f, 0.0f, 1.0f, 1.0f, 0.0f, 1.0f),
        )
        GuiPortrait.draw(listOf(root, crossing), MMat4f().unsafe, 0, 0, 10, 10, Vec2f.EMPTY, 1.0f, consumer, null, cull = true)
        assertTrue(calls.size > 1)
        assertTrue(calls.any { (positions, _) -> (0 until 4).any { kotlin.math.abs(positions[it * 2 + 1] - 2.0f) < 1.0e-4f } })
        for ((positions, glintUV) in calls) {
            for (vertex in 0 until 4) {
                val x = positions[vertex * 2]
                val y = positions[vertex * 2 + 1]
                assertEquals((x - 1.0f) / 2.0f, glintUV[vertex * 2], 1.0e-4f)
                assertEquals((y - 1.0f) / 2.0f, glintUV[vertex * 2 + 1], 1.0e-4f)
            }
        }
    }

    private companion object {
        val IDENTIFIED = Proxy.newProxyInstance(ShaderTexture::class.java.classLoader, arrayOf(ShaderTexture::class.java)) { _, method, _ -> if (method.name == "getShaderId") 0x1000 else null } as ShaderTexture
        val TEXTURE = Proxy.newProxyInstance(ShaderTexture::class.java.classLoader, arrayOf(ShaderTexture::class.java)) { _, _, _ -> null } as ShaderTexture
    }
}
