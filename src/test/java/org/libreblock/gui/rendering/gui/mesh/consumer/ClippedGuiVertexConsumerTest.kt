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
package org.libreblock.gui.rendering.gui.mesh.consumer

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.collections.primitive.floats.HeapFloatList
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.glint.ItemGlint
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GuiMeshBuilder
import org.libreblock.gui.rendering.gui.mesh.consumer.ClippedGuiVertexConsumer.Companion.scissor
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.dynamic.HeldTextures
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import kotlin.math.abs

/** GUI scissors (ui/widgets statements 29 and 73, rendering/shaders-core statement 7) */
class ClippedGuiVertexConsumerTest {
    private object Plain : ShaderTexture {
        override val shaderId = 0
        override val transparency = TextureTransparencies.OPAQUE
        override fun transformUV(uv: Vec2f) = uv
        override fun transformUV(u: Float, v: Float) = PackedUV(u, v)
        override fun transformU(u: Float) = u
        override fun transformV(v: Float) = v
        override fun transformUV(uv: PackedUV) = uv
    }

    private val texture = Plain
    private val white = RGBAColor(255, 255, 255, 255)

    private class Recorder : GuiVertexConsumer {
        val quads = ArrayList<List<FloatArray>>()

        override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?, glintUV: FloatArray?) {
            quads += List(4) { floatArrayOf(positions[it * 2], positions[it * 2 + 1], uv[it].u, uv[it].v) }
        }

        override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            quads += listOf(floatArrayOf(startX, startY, uvStartX, uvStartY), floatArrayOf(endX, endY, uvEndX, uvEndY))
        }

        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) = Unit
        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) = Unit
    }

    private class Cache(override val framebuffer: Vec2f? = null) : CachedGuiVertexConsumer {
        override val data = HeapFloatList(64)
        override val held = HeldTextures()
        override val halfSize = Vec2f(50, 50)
        override val white: ShaderTexture = Plain
        override fun ensureSize(primitives: Int) = Unit

        /** Vertices in GUI pixels */
        fun vertices() = data.toArray().let { data -> (data.indices step GuiMeshBuilder.GUIMeshStruct.floats).map { Vec2f((data[it] + 1.0f) * 50, (1.0f - data[it + 1]) * 50) } }
    }

    private fun near(a: Float, b: Float) = abs(a - b) < 0.001f

    @Test
    fun `nested scissors intersect`() {
        val recorder = Recorder()
        val inner = recorder.scissor(0.0f, 0.0f, 10.0f, 10.0f).scissor(5.0f, 5.0f, 20.0f, 20.0f)
        assertSame(recorder, inner.parent)
        assertEquals(listOf(5.0f, 5.0f, 10.0f, 10.0f), listOf(inner.x0, inner.y0, inner.x1, inner.y1))
    }

    @Test
    fun `quads are cut with their texture coordinates`() {
        val recorder = Recorder()
        recorder.scissor(5.0f, 0.0f, 10.0f, 10.0f).addQuad(0.0f, 0.0f, 20.0f, 10.0f, texture, 0.0f, 0.0f, 1.0f, 1.0f, white, null)
        val (start, end) = recorder.quads.single()
        assertEquals(listOf(5.0f, 0.0f, 0.25f, 0.0f), start.toList())
        assertEquals(listOf(10.0f, 10.0f, 0.5f, 1.0f), end.toList())
    }

    @Test
    fun `outside draws nothing`() {
        val recorder = Recorder()
        recorder.scissor(0.0f, 0.0f, 10.0f, 10.0f).addQuad(20.0f, 0.0f, 30.0f, 10.0f, texture, 0.0f, 0.0f, 1.0f, 1.0f, white, null)
        recorder.scissor(0.0f, 0.0f, 10.0f, 10.0f).scissor(20.0f, 0.0f, 30.0f, 10.0f).addQuad(0.0f, 0.0f, 30.0f, 10.0f, texture, 0.0f, 0.0f, 1.0f, 1.0f, white, null)
        assertTrue(recorder.quads.isEmpty())
    }

    @Test
    fun `projected quads are cut to a polygon`() {
        val recorder = Recorder()
        val positions = floatArrayOf(5.0f, 0.0f, 10.0f, 5.0f, 5.0f, 10.0f, 0.0f, 5.0f)
        val uv = PackedUVArray().apply { set(0, PackedUV(0.5f, 0.0f)); set(1, PackedUV(1.0f, 0.5f)); set(2, PackedUV(0.5f, 1.0f)); set(3, PackedUV(0.0f, 0.5f)) }
        recorder.scissor(0.0f, 0.0f, 5.0f, 10.0f).addQuad(positions, uv, texture, white, null)
        val quad = recorder.quads.single()
        assertTrue(quad.all { it[0] <= 5.0f })
        val corners = listOf(Vec2f(5, 0), Vec2f(5, 10), Vec2f(0, 5))
        assertTrue(quad.all { vertex -> corners.any { near(it.x, vertex[0]) && near(it.y, vertex[1]) } })
        assertTrue(corners.all { corner -> quad.any { near(corner.x, it[0]) && near(corner.y, it[1]) } })
        val bottom = quad.first { near(it[1], 10.0f) }
        assertTrue(abs(bottom[2] - 0.5f) < 0.01f && abs(bottom[3] - 1.0f) < 0.01f)
    }

    @Test
    fun `cached child quads are cut in mesh space`() {
        val parent = Cache()
        val child = Cache()
        child.addQuad(0.0f, 0.0f, 20.0f, 10.0f, texture, 0.0f, 0.0f, 1.0f, 1.0f, white, null)
        child.addQuad(0.0f, 20.0f, 4.0f, 30.0f, texture, 0.0f, 0.0f, 1.0f, 1.0f, white, null)
        parent.scissor(5.0f, 0.0f, 10.0f, 10.0f).add(child)
        val vertices = parent.vertices()
        assertEquals(4, vertices.size)
        assertTrue(vertices.all { (near(it.x, 5.0f) || near(it.x, 10.0f)) && it.y in -0.001f..10.001f })
    }

    @Test
    fun `cached child foil uv is cut per corner`() {
        class Vertex(val x: Float, val y: Float, val texture: Int, val tint: Int)

        val parent = Cache()
        val child = Cache()
        val uv = PackedUVArray().apply {
            set(0, PackedUV(0.0f, 0.0f)); set(1, PackedUV(1.0f, 0.0f)); set(2, PackedUV(1.0f, 1.0f)); set(3, PackedUV(0.0f, 1.0f))
        }
        val glint = floatArrayOf(0.0f, 0.0f, 0.5f, 0.0f, 0.5f, 0.5f, 0.0f, 0.5f)
        child.addQuad(floatArrayOf(0.0f, 0.0f, 20.0f, 0.0f, 20.0f, 10.0f, 0.0f, 10.0f), uv, texture, white, GUIVertexOptions(glint = ItemGlint.SPECIAL), glint)
        parent.scissor(5.0f, 0.0f, 10.0f, 10.0f).add(child)
        val data = parent.data.toArray()
        val stride = GuiMeshBuilder.GUIMeshStruct.floats
        val vertices = (0 until data.size / stride).map {
            val index = it * stride
            Vertex(data[index], data[index + 1], data[index + 4].toRawBits(), data[index + 5].toRawBits())
        }
        val overlay = vertices.filter { (it.texture and ItemGlint.OVERLAY) != 0 }
        assertEquals(4, overlay.size)
        for (vertex in overlay) {
            val pixelX = (vertex.x + 1.0f) * 50.0f
            val pixelY = (1.0f - vertex.y) * 50.0f
            val u = (vertex.tint and 0xFFFF).toShort().toFloat() / 65536.0f
            val v = ((vertex.tint ushr 16) and 0xFFFF).toShort().toFloat() / 65536.0f
            assertTrue(near(u, pixelX / 20.0f * 0.5f), "u $u at $pixelX")
            assertTrue(near(v, pixelY / 10.0f * 0.5f), "v $v at $pixelY")
        }
        val base = vertices.filter { (it.texture and ItemGlint.OVERLAY) == 0 }
        assertEquals(4, base.size)
        assertTrue(base.all { it.tint == white.rgba && (it.texture and ItemGlint.SPECIAL) != 0 })
    }

    @Test
    fun `scissors round to framebuffer pixels`() {
        val fractional = ClippedGuiVertexConsumer.framebufferRect(10.3f, 20.3f, 50.6f, 60.7f, 2.0f, Vec2f(1000, 800))!!
        assertEquals(listOf(10.0f, 20.5f, 50.5f, 60.5f), fractional.toList())
        val clamped = ClippedGuiVertexConsumer.framebufferRect(0.0f, 0.0f, 600.0f, 500.0f, 2.0f, Vec2f(1000, 800))!!
        assertEquals(listOf(0.0f, 0.0f, 500.0f, 400.0f), clamped.toList())
        val odd = ClippedGuiVertexConsumer.framebufferRect(1.0f, 1.0f, 4.0f, 4.0f, 1.5f, Vec2f(1000, 800))!!
        // gui scale 1.5: left floor(1.5) = 1, top 1.5, height floor(6 - 1.5) = 4 below the bottom edge 6, so the top edge lands on pixel 2
        val pixels = odd.map { it * 1.5f }
        listOf(1.0f, 2.0f, 6.0f, 6.0f).forEachIndexed { index, expected -> assertTrue(near(pixels[index], expected), "$pixels") }
        assertNull(ClippedGuiVertexConsumer.framebufferRect(10.0f, 10.0f, 10.4f, 20.0f, 2.0f, Vec2f(1000, 800)))
        assertNull(ClippedGuiVertexConsumer.framebufferRect(10.0f, 10.0f, 20.0f, 10.3f, 2.0f, Vec2f(1000, 800)))
        assertNull(ClippedGuiVertexConsumer.framebufferRect(10.0f, 10.0f, 5.0f, 20.0f, 2.0f, Vec2f(1000, 800)))
    }

    @Test
    fun `quads are cut at the framebuffer scissor and skipped by a zero-size one`() {
        val cache = Cache(Vec2f(200, 200))
        cache.scissor(10.3f, 20.3f, 50.6f, 60.7f).addQuad(0.0f, 0.0f, 100.0f, 100.0f, texture, 0.0f, 0.0f, 1.0f, 1.0f, white, null)
        val vertices = cache.vertices()
        assertEquals(4, vertices.size)
        assertTrue(near(vertices.minOf { it.x }, 10.0f) && near(vertices.maxOf { it.x }, 50.5f), "$vertices")
        assertTrue(near(vertices.minOf { it.y }, 20.5f) && near(vertices.maxOf { it.y }, 60.5f), "$vertices")

        val empty = Cache(Vec2f(200, 200))
        empty.scissor(10.0f, 10.0f, 10.4f, 20.0f).addQuad(0.0f, 0.0f, 100.0f, 100.0f, texture, 0.0f, 0.0f, 1.0f, 1.0f, white, null)
        val child = Cache()
        child.addQuad(0.0f, 0.0f, 20.0f, 20.0f, texture, 0.0f, 0.0f, 1.0f, 1.0f, white, null)
        empty.scissor(10.0f, 10.0f, 10.4f, 20.0f).add(child)
        assertEquals(0, empty.vertices().size)

        val plain = Cache()
        plain.scissor(10.3f, 20.3f, 50.6f, 60.7f).addQuad(0.0f, 0.0f, 100.0f, 100.0f, texture, 0.0f, 0.0f, 1.0f, 1.0f, white, null)
        assertTrue(near(plain.vertices().minOf { it.x }, 10.3f), "without framebuffer pixels the scissor stays in GUI pixels")
    }
}
