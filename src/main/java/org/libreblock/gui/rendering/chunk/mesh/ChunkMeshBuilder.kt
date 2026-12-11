/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.chunk.mesh

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.sorting.TranslucentSorting
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.system.base.MeshUtil.buffer
import org.libreblock.gui.rendering.system.base.query.QueryTypes
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.builder.quad.QuadConsumer.Companion.iterate
import org.libreblock.gui.rendering.util.mesh.builder.quad.QuadMeshBuilder
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray

class ChunkMeshBuilder(context: RenderContext, estimate: Int) : QuadMeshBuilder(context, ChunkMeshStruct, estimate), BlockVertexConsumer {

    inline fun addVertex(x: Float, y: Float, z: Float, aUV: Float, texture: ShaderTexture, lightTint: Int) = data.add(
        x, y, z,
        aUV,
        texture.shaderId.buffer(),
        lightTint.buffer(),
    )

    fun addVertex(x: Float, y: Float, z: Float, ao: Int, uv: PackedUV, texture: ShaderTexture, light: Int, tint: RGBColor) {
        val level = LightLevel(light.toByte())
        addVertex(x, y, z, Float.fromBits(uv.raw.toBits() or (level.block shl 28)), texture, (level.sky shl 28) or tint.rgb)
    }

    override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) {
        val level = LightLevel(light.toByte())
        val packed = (level.block shl 4) or (level.sky shl 20)
        LIGHT.get().let { it.fill(packed); addQuad(offset, positions, uv, texture, it, COLOR.get().apply { fill(tint.rgb) }) }
    }

    override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, transparency: TextureTransparencies, light: IntArray, color: IntArray) = addQuad(offset, positions, uv, texture, light, color)

    fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: IntArray, color: IntArray) {
        ensureSize(1)

        iterate {
            val vertexOffset = it * Vec3f.LENGTH
            val aUV = Float.fromBits(uv.raw[it].toBits() or ((light[it] and 0xFF) shl 24))
            val lightTint = ((light[it] shr 16 and 0xFF) shl 24) or (color[it] and 0xFFFFFF)
            addVertex(
                offset.x + positions[vertexOffset], offset.y + positions[vertexOffset + 1], offset.z + positions[vertexOffset + 2],
                aUV,
                texture,
                lightTint
            )
        }
        addIndexQuad()
    }

    /** Sorts the quads back to front (translucent terrain) and keeps their centres for resorting */
    var sorted = false

    override fun bake(): ChunkMesh {
        if (!sorted) return ChunkMesh(createVertexBuffer(), context.system.createQuery(QueryTypes.FRAGMENTS))
        val data = data.toArray()
        val stride = struct.floats * 4
        val centres = FloatArray(data.size / stride * 3) { (data[it / 3 * stride + it % 3] + data[it / 3 * stride + struct.floats * 2 + it % 3]) * 0.5f }
        val camera = context.camera.matrix.position
        val indices = TranslucentSorting.indices(TranslucentSorting.order(centres, camera.x, camera.y, camera.z), remap)
        index.clear()
        for (index in indices) this.index.add(index)

        return ChunkMesh(createVertexBuffer(), context.system.createQuery(QueryTypes.FRAGMENTS), centres, remap)
    }

    companion object {
        private val LIGHT = ThreadLocal.withInitial { IntArray(4) }
        private val COLOR = ThreadLocal.withInitial { IntArray(4) }
    }

    data class ChunkMeshStruct(
        val position: Vec3f,
        val uv: PackedUV,
        val texture: ShaderTexture,
        val lightTint: Int,
    ) {
        companion object : MeshStruct(ChunkMeshStruct::class)
    }
}
