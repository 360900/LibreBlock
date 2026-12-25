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

package org.libreblock.gui.rendering.shader.pack.text

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.collections.primitive.floats.HeapFloatList
import de.bixilon.kutil.collections.primitive.ints.HeapIntList
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.gui.mesh.GuiMeshBuilder
import org.libreblock.gui.rendering.gui.mesh.GuiMeshCache
import org.libreblock.gui.rendering.gui.mesh.consumer.ClippedGuiVertexConsumer
import org.libreblock.gui.rendering.gui.mesh.consumer.ClippedGuiVertexConsumer.Companion.scissor
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.shader.pack.PackScissor
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.base.buffer.vertex.VertexBuffer
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.dummy.texture.DummyTexture
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.*
import org.testng.annotations.Test

@Test(groups = ["rendering"])
class PackGuiMeshIT {
    private val gui = GuiRenderTestUtil.create(Vec2f(200.0f, 100.0f)).apply { context.packText = PackText::class.java.allocate() }
    private val framebuffer = Vec2f(400.0f, 200.0f)

    private fun texture(id: Int): ShaderTexture = object : ShaderTexture by DummyTexture() {
        override val shaderId get() = id
    }

    private val page = ShaderTextureIds.of(5, 3)

    private fun GuiVertexConsumer.glyph(x: Float, y: Float, id: Int = page) = addChar(Vec2f(x, y), Vec2f(x + 6.0f, y + 8.0f), texture(id), Vec2f(0.25f, 0.25f), Vec2f(0.5f, 0.5f), 1.0f, -1.0f, ChatColors.RED, null)

    private fun cache() = GuiMeshCache(gui.context, gui.halfSize, data = HeapFloatList(24))

    private fun build(cache: GuiMeshCache): PackGuiMesh? {
        val buffer: VertexBuffer = DummyVertexBuffer::class.java.allocate()
        return PackGuiMesh.Builder(gui.context, cache.halfSize, framebuffer, 6).build(cache.data.toArray()) { _, _ -> }?.invoke(buffer)
    }

    private fun PackGuiMesh.corners(quad: Int) = (0 until 4).map { corner -> (0 until 5).map { Float.fromBits(vertices[(quad * 4 + corner) * PackTextVertices.INTS + it]) } }

    private fun assertCorners(actual: List<List<Float>>, vararg expected: List<Float>) {
        for ((a, e) in actual.zip(expected)) for ((x, y) in a.zip(e)) assertEquals(x, y, 0.001f)
    }

    fun `quads that are no text leave the mesh as it is`() {
        assertNull(build(cache().apply { addQuad(Vec2f(0.0f, 0.0f), Vec2f(5.0f, 5.0f), ChatColors.WHITE, null) }))
    }

    fun `glyphs are in GUI pixels from the top left corner down`() {
        val mesh = build(cache().apply { glyph(10.0f, 20.0f) })!!
        assertCorners(mesh.corners(0), listOf(11.0f, 20.0f, 0.0f, 0.25f, 0.25f), listOf(9.0f, 28.0f, 0.0f, 0.25f, 0.5f), listOf(15.0f, 28.0f, 0.0f, 0.5f, 0.5f), listOf(17.0f, 20.0f, 0.0f, 0.5f, 0.25f))
        assertEquals(mesh.vertices[5], Integer.reverseBytes(ChatColors.RED.rgba))
        assertEquals(mesh.texts, listOf(PackGuiMesh.Text(page, 0, 1, null)))
    }

    fun `rectangles start at the bottom left corner`() {
        val white = gui.context.textures.whiteTexture.texture
        val mesh = build(cache().apply { addChar(Vec2f(10.0f, 20.0f), Vec2f(30.0f, 21.0f), white, Vec2f(0.0f, 0.0f), Vec2f(1.0f, 1.0f), 0.0f, 0.0f, ChatColors.WHITE, null) })!!
        assertEquals(mesh.corners(0).map { it.take(2).map { value -> Math.round(value) } }, listOf(listOf(10, 21), listOf(30, 21), listOf(30, 20), listOf(10, 20)))
    }

    fun `runs keep the order of quads and glyphs`() {
        val other = ShaderTextureIds.of(5, 4)
        val mesh = build(cache().apply {
            addQuad(Vec2f(0.0f, 0.0f), Vec2f(5.0f, 5.0f), ChatColors.WHITE, null)
            glyph(0.0f, 0.0f); glyph(10.0f, 0.0f); glyph(20.0f, 0.0f, other)
            addQuad(Vec2f(0.0f, 0.0f), Vec2f(5.0f, 5.0f), ChatColors.WHITE, null)
        })!!
        assertEquals(mesh.runs.map { it.first to it.count }, listOf(0 to 6, 6 to 12, 18 to 6, 24 to 6))
        assertEquals(mesh.texts, listOf(null, PackGuiMesh.Text(page, 0, 2, null), PackGuiMesh.Text(other, 8, 1, null), null))
    }

    fun `a scissor leaves glyphs whole and nested ones are intersected`() {
        val child = cache().apply { scissor(0.0f, 0.0f, 13.0f, 50.0f).glyph(10.0f, 20.0f) }
        val parent = cache()
        ClippedGuiVertexConsumer(parent, 11.0f, 0.0f, 100.0f, 25.0f).add(child)
        parent.glyph(50.0f, 50.0f)
        val mesh = build(parent)!!
        // two framebuffer pixels per GUI pixel, y from the bottom
        assertEquals(mesh.texts, listOf(PackGuiMesh.Text(page, 0, 1, PackScissor(22, 150, 4, 50)), PackGuiMesh.Text(page, 4, 1, null)))
        assertCorners(mesh.corners(0), listOf(11.0f, 20.0f))
    }

    fun `clipped glyphs share a draw`() {
        val mesh = build(cache().apply { scissor(0.0f, 0.0f, 100.0f, 10.0f).run { glyph(0.0f, 0.0f); glyph(10.0f, 5.0f) } })!!
        assertEquals(mesh.texts, listOf(PackGuiMesh.Text(page, 0, 2, PackScissor(0, 180, 200, 20))))
    }

    fun `the marks do not reach the shader of the interface`() {
        val data = cache().apply { scissor(0.0f, 0.0f, 100.0f, 10.0f).glyph(0.0f, 0.0f) }.data.toArray()
        PackGuiMesh.Builder(gui.context, gui.halfSize, framebuffer, 6).build(data) { index, value -> data[index] = value }
        assertEquals((0 until 8).map { data[it * GuiMeshBuilder.GUIMeshStruct.floats + 4].toRawBits() }, List(4) { 0 } + List(4) { page })
    }

    fun `the marks go without native memory too`() {
        val data = cache().apply { glyph(0.0f, 0.0f) }.data
        val builder = GuiMeshBuilder(gui.context, gui.halfSize, data, HeapIntList(6), kept = true)
        builder.fixIndex()
        assertTrue(builder.bake() is PackGuiMesh)
        assertEquals((0 until 4).map { data[it * GuiMeshBuilder.GUIMeshStruct.floats + 4].toRawBits() }, List(4) { page })
    }

    fun `world text and maps start with the same corners`() {
        fun quad(page: Int, vararg corners: Pair<Float, Float>) = corners.flatMap { (x, y) -> listOf(x, y, 0.0f, x, y, Float.fromBits(page), 0.0f) }.toFloatArray()
        fun PackTextQuads.positions() = (0 until 4).map { data[it * PackTextQuads.FLOATS] to data[it * PackTextQuads.FLOATS + 1] }
        val a = 0.2f; val b = 0.8f
        val glyph = listOf(a to a, a to b, b to b, b to a)
        val rectangle = listOf(a to b, b to b, b to a, a to a)
        val white = gui.context.textures.whiteTexture.texture.shaderId
        for ((orders, input) in listOf(
            (PackTextCorners.TOP_GLYPH to PackTextCorners.TOP_RECTANGLE) to arrayOf(a to a, a to b, b to b, b to a),
            (PackTextCorners.CLOCKWISE_GLYPH to PackTextCorners.CLOCKWISE_RECTANGLE) to arrayOf(a to a, b to a, b to b, a to b),
            (PackTextCorners.BOTTOM_GLYPH to PackTextCorners.BOTTOM_RECTANGLE) to arrayOf(a to b, b to b, b to a, a to a),
        )) {
            assertEquals(PackTextQuads.Builder(gui.context, orders.first, orders.second).build(quad(page, *input)).positions(), glyph)
            assertEquals(PackTextQuads.Builder(gui.context, orders.first, orders.second).build(quad(white, *input)).positions(), rectangle)
        }
    }
}
