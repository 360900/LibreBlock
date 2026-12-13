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

package org.libreblock.gui.rendering.chunk.shader

import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.fade.ChunkFade
import org.libreblock.gui.rendering.chunk.mesh.ChunkMesh
import org.libreblock.gui.rendering.chunk.mesh.TerrainPacking
import org.libreblock.gui.rendering.chunk.mesh.types.ChunkMeshTypes
import org.libreblock.gui.rendering.system.base.RenderSystem
import org.libreblock.gui.rendering.system.base.buffer.texel.TexelBuffer
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyTexelBuffer
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.nio.IntBuffer

/** The chunk section values of rendering/shaders-core statement 25 in multidraw mode, drawn in list order (rendering/terrain rule 83). */
@Test(groups = ["chunk_renderer"])
class TerrainUniformsTest {
    private val offset = BlockPosition(32, -16, 48)

    private class System : RenderSystem by DummyRenderSystem(RenderContext::class.java.allocate()) {
        val buffers = ArrayList<DummyTexelBuffer>()
        val batches = ArrayList<List<Int>>()
        val binds = ArrayList<Any>()
        override fun createTexelBuffer(data: IntBuffer, shared: Boolean) = DummyTexelBuffer(data).also { buffers += it }
        override fun drawQuads(quads: IntArray, count: Int) {
            batches += quads.copyOf(count).toList()
        }
    }

    private class Slice(override val start: Int, override val texture: Any, private val system: System) : TexelBuffer by DummyTexelBuffer(IntArray(4)) {
        override fun bind(unit: Int) {
            system.binds += texture
        }
    }

    private fun meshes(system: System, count: Int, texture: (Int) -> Any = { "arena" }, fadeStart: Long = 0L) = List(count) {
        ChunkMesh(Slice(it * 1000, texture(it), system), SectionPosition(it % 7 - 3, it / 7 % 24 - 4, it / 3 + 1), it * 3 + 1).apply { this.fadeStart = fadeStart + it }
    }

    /** The section values of the draws of [mesh] */
    private fun values(mesh: ChunkMesh, time: Long, fade: Float) = List((mesh.faces + RenderSystem.MAX_DRAW_QUADS - 1) / RenderSystem.MAX_DRAW_QUADS) {
        listOf((mesh.section.x shl 4) - offset.x, (mesh.section.y shl 4) - offset.y, (mesh.section.z shl 4) - offset.z, ChunkFade.visibility(time - mesh.fadeStart, fade).toRawBits(), mesh.buffer.start + it * RenderSystem.MAX_DRAW_QUADS * TerrainPacking.FACE_TEXELS, mesh.buffer.start + mesh.quads)
    }

    private fun frame(system: System, uniforms: TerrainUniforms, meshes: List<ChunkMesh>, time: Long, fade: Float = 0.75f): List<IntRange> {
        val before = system.buffers.sumOf { it.updates.size }
        uniforms.sections(ChunkMeshTypes.OPAQUE, meshes, offset, time, fade)
        val gpu = system.buffers.last().data
        val expected = meshes.flatMap { values(it, time, fade) }
        for ((draw, values) in expected.withIndex()) {
            assertEquals(gpu.copyOfRange(draw * TerrainUniforms.SECTION_INTS, draw * TerrainUniforms.SECTION_INTS + 6).toList(), values, "draw $draw")
        }
        return system.buffers.flatMap { it.updates }.drop(before)
    }

    fun `every draw reads its section values`() {
        val system = System()
        frame(system, TerrainUniforms(system), meshes(system, 300), 10_000L)
    }

    fun `a mesh with more faces than a draw holds gets several draws`() {
        val system = System()
        val uniforms = TerrainUniforms(system)
        val meshes = listOf(ChunkMesh(Slice(500, "arena", system), SectionPosition(1, 2, 3), RenderSystem.MAX_DRAW_QUADS * 2 + 5), ChunkMesh(Slice(9, "arena", system), SectionPosition(0, 0, 0), 7))
        frame(system, uniforms, meshes, 10_000L)
        val bases = ArrayList<Int>()
        uniforms.draw(ChunkMeshTypes.OPAQUE, meshes) { bases += it }
        assertEquals(system.batches, listOf(listOf(RenderSystem.MAX_DRAW_QUADS, RenderSystem.MAX_DRAW_QUADS, 5, 7)))
        assertEquals(bases, listOf(0))
    }

    fun `draws keep the list order and share a batch while they share a texture`() {
        val system = System()
        val uniforms = TerrainUniforms(system)
        val textures = listOf("a", "a", "b", "a", "a")
        val meshes = meshes(system, textures.size, { textures[it] })
        frame(system, uniforms, meshes, 10_000L)
        val bases = ArrayList<Int>()
        uniforms.draw(ChunkMeshTypes.OPAQUE, meshes) { bases += it }
        assertEquals(system.binds, listOf("a", "b", "a"))
        assertEquals(system.batches, listOf(listOf(1, 4), listOf(7), listOf(10, 13)))
        assertEquals(bases, listOf(0, 2, 3))
    }

    fun `batches hold at most the draws of one call`() {
        val system = System()
        val uniforms = TerrainUniforms(system)
        val meshes = meshes(system, RenderSystem.MAX_DRAWS * 2 + 88)
        frame(system, uniforms, meshes, 10_000L)
        val bases = ArrayList<Int>()
        uniforms.draw(ChunkMeshTypes.OPAQUE, meshes) { bases += it }
        assertEquals(system.batches.map { it.size }, listOf(RenderSystem.MAX_DRAWS, RenderSystem.MAX_DRAWS, 88))
        assertEquals(system.batches.flatten(), meshes.map { it.faces })
        assertEquals(bases, listOf(0, RenderSystem.MAX_DRAWS, RenderSystem.MAX_DRAWS * 2))
    }

    fun `uploads stay small`() {
        val system = System()
        val uploads = frame(system, TerrainUniforms(system), meshes(system, 1000), 10_000L)
        assertTrue(uploads.size > 1)
        assertTrue(uploads.all { it.last - it.first + 1 <= RenderSystem.UPLOAD_INTS }, uploads.toString())
    }

    fun `an unchanged frame uploads nothing`() {
        val system = System()
        val uniforms = TerrainUniforms(system)
        val meshes = meshes(system, 300)
        frame(system, uniforms, meshes, 10_000L)
        assertEquals(frame(system, uniforms, meshes, 20_000L), emptyList<IntRange>())
    }

    fun `only changed blocks are uploaded`() {
        val system = System()
        val uniforms = TerrainUniforms(system)
        val meshes = meshes(system, 600)
        frame(system, uniforms, meshes, 10_000L)
        meshes[400].fadeStart = 9_900L
        val uploads = frame(system, uniforms, meshes, 10_000L)
        assertEquals(uploads.size, 1)
        assertTrue(400 * TerrainUniforms.SECTION_INTS in uploads.single())
    }

    fun `fading sections and a changed order are uploaded`() {
        val system = System()
        val uniforms = TerrainUniforms(system)
        val meshes = meshes(system, 200, fadeStart = 9_800L)
        frame(system, uniforms, meshes, 10_000L)
        frame(system, uniforms, meshes, 10_100L)
        frame(system, uniforms, meshes.reversed(), 10_100L)
        frame(system, uniforms, meshes.subList(50, 120), 10_200L)
    }

    fun `a grown buffer is uploaded whole`() {
        val system = System()
        val uniforms = TerrainUniforms(system)
        frame(system, uniforms, meshes(system, 10), 10_000L)
        frame(system, uniforms, meshes(system, 500), 10_000L)
        assertEquals(system.buffers.size, 2)
    }
}
