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
import org.libreblock.gui.rendering.chunk.mesh.types.ChunkMeshTypes
import org.libreblock.gui.rendering.system.base.RenderSystem
import org.libreblock.gui.rendering.system.base.buffer.GpuBufferStates
import org.libreblock.gui.rendering.system.base.buffer.uniform.FloatUniformBuffer
import org.lwjgl.system.MemoryUtil.memAddress
import org.lwjgl.system.MemoryUtil.memAllocFloat
import org.lwjgl.system.MemoryUtil.memIntBuffer

/**
 * The Terrain and Chunk section uniform blocks of rendering/shaders-core (Uniform buffer std140 byte layouts), single-draw mode.
 * The sections of a layer are written once per frame into its own buffer, each at a multiple of the device's offset alignment, and every draw binds its range.
 */
class TerrainUniforms(private val system: RenderSystem) {
    private var terrain: FloatUniformBuffer? = null
    private val matrix = FloatArray(16)
    private val sections = arrayOfNulls<FloatUniformBuffer>(ChunkMeshTypes.VALUES.size)
    val stride = (SECTION_SIZE + system.uniformBufferAlignment - 1) / system.uniformBufferAlignment * system.uniformBufferAlignment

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

    /** Writes the section block of every mesh of [meshes] (in draw order) and binds the section block of [shader] */
    fun sections(shader: TerrainShader, type: ChunkMeshTypes, meshes: List<ChunkMesh>, offset: BlockPosition, time: Long, fade: Float) {
        val buffer = buffer(type, meshes.size)
        val data = memIntBuffer(memAddress(buffer.data), buffer.data.capacity())
        val ints = stride / Int.SIZE_BYTES
        for ((index, mesh) in meshes.withIndex()) {
            val start = index * ints
            data.put(start + 0, (mesh.section.x shl 4) - offset.x)
            data.put(start + 1, (mesh.section.y shl 4) - offset.y)
            data.put(start + 2, (mesh.section.z shl 4) - offset.z)
            data.put(start + 3, ChunkFade.visibility(time - mesh.fadeStart, fade).toRawBits())
            data.put(start + 4, 0)
            data.put(start + 5, mesh.quads)
        }
        if (meshes.isNotEmpty()) buffer.upload(0, meshes.size * ints - 1)
        buffer.use(shader, TerrainShader.SECTION)
    }

    /** Binds the section block of the [index]th mesh of the last [sections] of [type] */
    fun bind(type: ChunkMeshTypes, index: Int) {
        sections[type.ordinal]!!.bind(index * stride, SECTION_SIZE)
    }

    private fun buffer(type: ChunkMeshTypes, count: Int): FloatUniformBuffer {
        val current = sections[type.ordinal]
        if (current != null && current.data.capacity() >= count * stride / Float.SIZE_BYTES) return current
        if (current?.state == GpuBufferStates.INITIALIZED) current.unload()
        val buffer = system.createFloatUniformBuffer(memAllocFloat(maxOf(64, count * 2) * stride / Float.SIZE_BYTES))
        buffer.init()
        sections[type.ordinal] = buffer
        return buffer
    }

    fun unload() {
        terrain?.takeIf { it.state == GpuBufferStates.INITIALIZED }?.unload()
        terrain = null
        for ((index, buffer) in sections.withIndex()) {
            if (buffer?.state == GpuBufferStates.INITIALIZED) buffer.unload()
            sections[index] = null
        }
    }

    companion object {
        /** mat4 model-view, ivec2 block atlas size: 72 bytes, aligned to 80 */
        const val TERRAIN_SIZE = 80

        /** ivec3 section origin, float visibility, ivec2 buffer start offsets in texels: 24 bytes, aligned to 32 */
        const val SECTION_SIZE = 32
    }
}
