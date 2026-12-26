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

import de.bixilon.kmath.mat.mat4.f.Mat4f
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.chunk.fade.ChunkFade
import org.libreblock.gui.rendering.chunk.mesh.ChunkMesh
import org.libreblock.gui.rendering.chunk.mesh.TerrainPacking
import org.libreblock.gui.rendering.chunk.mesh.types.ChunkMeshTypes
import org.libreblock.gui.rendering.system.base.RenderSystem
import org.libreblock.gui.rendering.system.base.buffer.GpuBufferStates
import org.libreblock.gui.rendering.system.base.buffer.texel.TexelBuffer
import org.libreblock.gui.rendering.system.base.buffer.uniform.FloatUniformBuffer
import org.lwjgl.system.MemoryUtil.memAddress
import org.lwjgl.system.MemoryUtil.memAllocFloat
import org.lwjgl.system.MemoryUtil.memAllocInt
import org.lwjgl.system.MemoryUtil.memIntBuffer

/**
 * The Terrain uniform block and the chunk section values of rendering/shaders-core statement 25 in multidraw mode.
 * Each draw of a layer reads its section origin, visibility and texel offsets from the layer's section buffer at its draw index; the buffer is written once per frame where it changed.
 * Draws run in list order, as many at once as share a texture (rendering/terrain rule 83).
 */
class TerrainUniforms(private val system: RenderSystem) {
    private var terrain: FloatUniformBuffer? = null
    private val matrix = FloatArray(16)
    private val sections = arrayOfNulls<TexelBuffer>(ChunkMeshTypes.VALUES.size)
    private val written = arrayOfNulls<IntArray>(ChunkMeshTypes.VALUES.size)
    private val uploaded = arrayOfNulls<IntArray>(ChunkMeshTypes.VALUES.size)
    private val quads = IntArray(RenderSystem.MAX_DRAWS)
    private var count = 0
    private var base = 0

    /** Writes the view-projection [matrix] when it changed and binds the terrain block of [shader] */
    fun terrain(shader: TerrainShader, matrix: Mat4f) {
        val buffer = terrain ?: system.createFloatUniformBuffer(memAllocFloat(TERRAIN_SIZE / Float.SIZE_BYTES)).also { it.init(); terrain = it; matrix._0.array.copyInto(this.matrix); write(it, matrix) }
        if (!matrix._0.array.contentEquals(this.matrix)) {
            matrix._0.array.copyInto(this.matrix)
            write(buffer, matrix)
        }
        buffer.use(shader, TerrainShader.TERRAIN)
    }

    private fun write(buffer: FloatUniformBuffer, matrix: Mat4f) {
        buffer.data.put(0, matrix._0.array)
        memIntBuffer(memAddress(buffer.data), TERRAIN_SIZE / Int.SIZE_BYTES).put(16, 0).put(17, 0)
        buffer.upload()
    }

    /** Writes the section values of every draw of [meshes] (in draw order) to the section buffer of [type] */
    fun sections(type: ChunkMeshTypes, meshes: List<ChunkMesh>, offset: BlockPosition, time: Long, fade: Float) {
        var draws = 0
        for (mesh in meshes) draws += draws(mesh)
        val data = written(type, draws * SECTION_INTS)
        var index = 0
        for (mesh in meshes) {
            val x = (mesh.section.x shl 4) - offset.x
            val y = (mesh.section.y shl 4) - offset.y
            val z = (mesh.section.z shl 4) - offset.z
            val visibility = ChunkFade.visibility(time - mesh.fadeStart, fade).toRawBits()
            val start = mesh.buffer.start
            for (draw in 0 until draws(mesh)) {
                data[index] = x
                data[index + 1] = y
                data[index + 2] = z
                data[index + 3] = visibility
                data[index + 4] = start + draw * RenderSystem.MAX_DRAW_QUADS * TerrainPacking.FACE_TEXELS
                data[index + 5] = start + mesh.quads
                index += SECTION_INTS
            }
        }
        upload(type, data, index)
    }

    /** Draws [meshes] with the values of the last [sections] of [type]; [base] sets the shader's index of the first section value of the next draws */
    fun draw(type: ChunkMeshTypes, meshes: List<ChunkMesh>, textureUnit: ((Int) -> Unit)? = null, base: (Int) -> Unit) {
        sections[type.ordinal]?.bind(system.textureUnits.sectionBuffer) ?: return
        val unit = system.textureUnits.texelBuffer
        var texture: Any? = null
        var image = -2
        this.base = 0
        for (mesh in meshes) {
            if (textureUnit != null && mesh.textureUnit != image) {
                flush(base)
                image = mesh.textureUnit
                textureUnit(image)
            }
            if (mesh.buffer.texture !== texture) {
                flush(base)
                mesh.buffer.bind(unit)
                texture = mesh.buffer.texture
            }
            for (draw in 0 until draws(mesh)) {
                quads[count++] = minOf(RenderSystem.MAX_DRAW_QUADS, mesh.faces - draw * RenderSystem.MAX_DRAW_QUADS)
                if (count == RenderSystem.MAX_DRAWS) flush(base)
            }
        }
        flush(base)
    }

    private fun flush(base: (Int) -> Unit) {
        if (count == 0) return
        base(this.base)
        system.drawQuads(quads, count)
        this.base += count
        count = 0
    }

    private fun draws(mesh: ChunkMesh) = maxOf(1, (mesh.faces + RenderSystem.MAX_DRAW_QUADS - 1) / RenderSystem.MAX_DRAW_QUADS)

    private fun written(type: ChunkMeshTypes, ints: Int): IntArray {
        val current = written[type.ordinal]
        if (current != null && current.size >= ints) return current
        return IntArray(maxOf(64 * SECTION_INTS, ints * 2)).also { written[type.ordinal] = it }
    }

    /** Uploads the [RenderSystem.UPLOAD_INTS] blocks of the first [count] ints of [data] that differ from the last upload: a threaded driver queues a small upload but waits for its whole command queue before a large one. */
    private fun upload(type: ChunkMeshTypes, data: IntArray, count: Int) {
        var buffer = sections[type.ordinal]
        if (buffer == null || buffer.texels * TexelBuffer.INTS < data.size) {
            if (buffer?.state == GpuBufferStates.INITIALIZED) buffer.unload()
            buffer = system.createTexelBuffer(memAllocInt(data.size)).apply { init() }
            sections[type.ordinal] = buffer
            uploaded[type.ordinal] = null
        }
        val previous = uploaded[type.ordinal]
        val fresh = previous == null
        val shadow = previous ?: IntArray(data.size).also { uploaded[type.ordinal] = it }
        var start = 0
        while (start < count) {
            val end = minOf(start + RenderSystem.UPLOAD_INTS, count)
            var changed = fresh
            for (index in start until end) {
                val value = data[index]
                if (shadow[index] == value) continue
                shadow[index] = value
                changed = true
            }
            if (changed) buffer.update(start / TexelBuffer.INTS, data, start, end)
            start = end
        }
    }

    fun unload() {
        terrain?.takeIf { it.state == GpuBufferStates.INITIALIZED }?.unload()
        terrain = null
        for ((index, buffer) in sections.withIndex()) {
            if (buffer?.state == GpuBufferStates.INITIALIZED) buffer.unload()
            sections[index] = null
            uploaded[index] = null
        }
    }

    companion object {
        /** mat4 model-view, ivec2 block atlas size: 72 bytes, aligned to 80 */
        const val TERRAIN_SIZE = 80

        /** Two texels per draw: ivec3 section origin, float visibility; int start of the face records and of the baked-quad table in texels */
        const val SECTION_INTS = 8
    }
}
