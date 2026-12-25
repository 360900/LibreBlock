/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package org.libreblock.gui.rendering.gui.mesh

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.collections.primitive.floats.HeapFloatList
import de.bixilon.kutil.collections.primitive.ints.HeapIntList
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.gui.elements.primitive.SelectionHighlight
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.GuiBlend.*
import org.libreblock.gui.rendering.gui.mesh.GuiMesh.Run
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.RenderSystem
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes.QUAD
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes.TRIANGLE
import org.libreblock.gui.rendering.system.base.buffer.vertex.VertexBuffer
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import org.libreblock.util.collections.MemoryOptions
import org.libreblock.util.collections.floats.BufferFloatList
import org.libreblock.util.collections.ints.BufferIntList
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.nio.FloatBuffer
import java.nio.IntBuffer

/** GUI quads use the front winding after the GUI y flip (rendering/shaders-core 1, 6). */
@Test(groups = ["rendering"])
class GuiMeshBuilderTest {
    private class Recorder(private val delegate: RenderSystem, primitive: PrimitiveTypes) : RenderSystem by delegate {
        override val primitives = setOf(primitive)
        var blend = NORMAL
        val draws = ArrayList<Run>()
        lateinit var vertices: FloatBuffer
        var indices: IntBuffer? = null

        override fun setBlendFunction(sourceRGB: BlendingFunctions, destinationRGB: BlendingFunctions, sourceAlpha: BlendingFunctions, destinationAlpha: BlendingFunctions) {
            blend = GuiBlend.entries.single { it.sourceRGB == sourceRGB && it.destinationRGB == destinationRGB && it.sourceAlpha == sourceAlpha && it.destinationAlpha == destinationAlpha }
        }

        override fun createVertexBuffer(struct: MeshStruct, data: FloatBuffer, primitive: PrimitiveTypes, index: IntBuffer?, reused: Boolean): VertexBuffer {
            vertices = data
            indices = index
            draws.clear()
            return object : VertexBuffer by delegate.createVertexBuffer(struct, data, primitive, index, reused) {
                override fun draw() = draw(0, index?.limit() ?: data.limit() / struct.floats)
                override fun draw(first: Int, count: Int) {
                    draws += Run(blend, first, count)
                }
            }
        }
    }

    private class Fixture(val primitive: PrimitiveTypes, val native: Boolean) : AutoCloseable {
        val gui = GuiRenderTestUtil.create()
        val system = Recorder(gui.context.system, primitive)
        val data = if (native) BufferFloatList(24) else HeapFloatList(24)
        val index = if (native) BufferIntList(6) else HeapIntList(6)
        val corners = if (primitive == TRIANGLE) listOf(0, 3, 2, 2, 1, 0) else listOf(0, 3, 2, 1)

        init {
            gui.context::system.forceSet(system)
        }

        fun draw(quads: Int, vararg runs: Run, emit: GuiMeshBuilder.() -> Unit) {
            val builder = GuiMeshBuilder(gui.context, gui.halfSize, data, index)
            builder.emit()
            assertEquals(builder.primitive, primitive)
            assertEquals(data.size, quads * 4 * builder.struct.floats)
            builder.fixIndex()
            val size = index.size
            index.toUnsafeNativeBuffer()?.let { assertEquals(it.limit(), size) }
            val mesh = builder.bake()
            assertEquals(data.size, quads * 4 * builder.struct.floats, "the list keeps its content")
            try {
                mesh.load()
                mesh.draw()
                val count = quads * corners.size
                assertEquals(mesh is GuiMesh, runs.isNotEmpty())
                assertEquals(system.draws, if (runs.isEmpty()) listOf(Run(NORMAL, 0, count)) else runs.toList())
                assertEquals(system.blend, NORMAL)
                assertEquals(size, count)
                assertEquals(system.vertices.position(), 0)
                assertEquals(system.vertices.remaining(), quads * 4 * builder.struct.floats)
                val indices = system.indices
                assertEquals(indices?.limit() ?: 0, count)
                assertEquals(indices?.position() ?: 0, 0)
                for (i in 0 until count) {
                    val vertex = indices!![i]
                    assertTrue(vertex in 0 until quads * 4)
                    assertEquals(vertex, (i / corners.size) * 4 + corners[i % corners.size])
                }
            } finally {
                mesh.dispose()
                if (!native) {
                    MemoryOptions.free(system.vertices)
                    system.indices?.let { MemoryOptions.free(it) }
                }
            }
        }

        override fun close() {
            data.free()
            index.free()
        }
    }

    fun `one plain rectangle draws the whole six index buffer`() {
        Fixture(TRIANGLE, true).use {
            it.draw(1) { addQuad(Vec2f.EMPTY, Vec2f(10, 10), ChatColors.WHITE, null) }
        }
    }

    fun `one inverted rectangle draws a six index range in a six index buffer`() {
        Fixture(TRIANGLE, true).use {
            it.draw(1, Run(INVERT, 0, 6)) { addQuad(Vec2f.EMPTY, Vec2f(10, 10), INVERT.texture(white), Vec2f.EMPTY, Vec2f(1, 1), ChatColors.WHITE, null) }
        }
    }

    fun `reused lists follow the current quads and ordered selection runs`() {
        for (primitive in listOf(TRIANGLE, QUAD)) for (native in listOf(true, false)) {
            Fixture(primitive, native).use { fixture ->
                val n = fixture.corners.size
                fun plain(quads: Int) = fixture.draw(quads) {
                    repeat(quads) { addQuad(Vec2f.EMPTY, Vec2f(10, 10), ChatColors.WHITE, null) }
                }
                plain(0)
                plain(8)
                fixture.draw(5, Run(NORMAL, 0, 2 * n), Run(INVERT, 2 * n, n), Run(ADD, 3 * n, n), Run(NORMAL, 4 * n, n)) {
                    val canvas = HudCanvas(fixture.gui, Vec2f.EMPTY, this, null)
                    canvas.fill(0, 0, 10, 10, HudCanvas.WHITE)
                    canvas.triangle(0f, 0f, 2f, 0f, 2f, 2f, HudCanvas.WHITE)
                    val cache = GuiMeshCache(context, halfSize)
                    SelectionHighlight.render(context.textures.whiteTexture, Vec2f.EMPTY, Vec2f(5, 5), cache, null)
                    add(cache)
                    canvas.fill(0, 0, 5, 5, HudCanvas.WHITE)
                }
                plain(1)
                plain(1)
                plain(0)
                plain(3)
                plain(21)
            }
        }
    }

    fun `fixing again before baking trims the old prefix and appends only missing quads`() {
        for (native in listOf(true, false)) {
            Fixture(TRIANGLE, native).use { fixture ->
                fixture.draw(2) {
                    repeat(3) { addQuad(Vec2f.EMPTY, Vec2f(10, 10), ChatColors.WHITE, null) }
                    fixIndex()
                    assertEquals(index.size, 18)
                    data.clear()
                    addQuad(Vec2f.EMPTY, Vec2f(10, 10), ChatColors.WHITE, null)
                    fixIndex()
                    assertEquals(index.size, 6)
                    addQuad(Vec2f.EMPTY, Vec2f(20, 20), ChatColors.WHITE, null)
                }
            }
        }
    }
}
