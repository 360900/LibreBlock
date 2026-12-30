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

package org.libreblock.gui.rendering.skeletal.mesh

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.shader.pack.model.ModelVertices
import org.libreblock.gui.rendering.system.base.MeshUtil.buffer
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.builder.quad.QuadConsumer.Companion.iterate
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import org.libreblock.gui.rendering.util.mesh.uv.array.UnpackedUVArray
import org.libreblock.util.Cleanup
import java.nio.FloatBuffer
import java.nio.IntBuffer

class SkeletalMesh(context: RenderContext, estimate: Int = 12) : AbstractSkeletalMeshBuilder(context, SkeletalMeshStruct, estimate) {
    private val quadTextures = ArrayList<ShaderTexture>()

    inline fun addVertex(x: Float, y: Float, z: Float, u: Float, v: Float, transformNormal: Float, texture: ShaderTexture) = data.add(
        x, y, z,
        u, v,
        transformNormal,
        texture.shaderId.buffer()
    )

    private fun addVertex(position: FaceVertexData, positionOffset: Int, uv: UnpackedUVArray, uvOffset: Int, transformNormal: Float, texture: ShaderTexture) = addVertex(
        position[positionOffset + 0], position[positionOffset + 1], position[positionOffset + 2],
        uv.raw[uvOffset + 0], uv.raw[uvOffset + 1],
        transformNormal,
        texture,
    )

    override fun addQuad(positions: FaceVertexData, uv: UnpackedUVArray, transform: Int, normal: Vec3f, texture: ShaderTexture, path: String) {
        val transformNormal = ((transform shl 12) or SkeletalMeshUtil.encodeNormal(normal)).buffer()

        iterate { addVertex(positions, it * Vec3f.LENGTH, uv, it * Vec2f.LENGTH, transformNormal, texture) }
        addIndexQuad()
        quadTextures += texture
    }

    override fun bake(): Mesh {
        val data: FloatArray
        val index: IntArray?
        try {
            data = _data?.toArray() ?: FloatArray(0)
            index = _index?.takeIf { !it.isEmpty }?.toArray()
        } finally {
            drop()
        }
        return TextureTrackingMesh(context, primitive, data, index, quadTextures)
    }


    data class SkeletalMeshStruct(
        val position: Vec3f,
        val uv: Vec2f,
        val transformNormal: Int,
        val texture: ShaderTexture,
    ) {
        companion object : MeshStruct(SkeletalMeshStruct::class)
    }

    companion object : SkeletalMeshBuilder {
        override fun buildMesh(context: RenderContext) = SkeletalMesh(context)
    }
}

private fun RenderContext.createBuffer(primitive: PrimitiveTypes, data: FloatArray, index: IntArray?) = system.createVertexBuffer(SkeletalMesh.SkeletalMeshStruct, FloatBuffer.wrap(data), primitive, index?.let { IntBuffer.wrap(it) }, false)

/** Keeps the vertices to rewrite the texture ids and coordinates when a resource reload moves a texture, changes its sampler or the part of its layer that it fills. */
internal class TextureTrackingMesh(
    private val context: RenderContext,
    private val primitive: PrimitiveTypes,
    private val data: FloatArray,
    private val index: IntArray?,
    quadTextures: List<ShaderTexture>,
) : Mesh(context.createBuffer(primitive, data, index)), ModelVertices {
    private val textures = ArrayList<ShaderTexture>()
    private val slots = IntArray(quadTextures.size) { quad ->
        val texture = quadTextures[quad]
        textures.indexOfFirst { it === texture }.takeIf { it >= 0 } ?: textures.size.also { textures += texture }
    }
    private var ids = IntArray(textures.size)
    /** How much of their layers the textures fill, width and height: as baked into [data] and as drawn */
    private val baked = ends()
    private var ends = baked

    fun textureUnit(): Int {
        val unit = ShaderTextureIds.array(textures.firstOrNull()?.shaderId ?: return -1)
        return if (textures.all { ShaderTextureIds.array(it.shaderId) == unit }) unit else -1
    }

    /** What is in the buffer */
    private var current = data

    override val vertices: FloatArray
        get() {
            if (changed()) refresh()
            return current
        }
    override val floats get() = SkeletalMesh.SkeletalMeshStruct.floats
    override fun texture(quad: Int) = textures[slots[quad]]

    init {
        for (quad in slots.indices) ids[slots[quad]] = data[textureOffset(quad * 4)].toRawBits()
    }

    override fun draw() {
        if (changed()) refresh()
        super.draw()
    }

    override fun drawInstanced(instances: Int) {
        if (changed()) refresh()
        super.drawInstanced(instances)
    }

    private fun changed(): Boolean {
        for (slot in textures.indices) {
            val texture = textures[slot]
            if (texture.shaderId != ids[slot] || texture.transformU(1.0f) != ends[slot * 2] || texture.transformV(1.0f) != ends[slot * 2 + 1]) return true
        }
        return false
    }

    private fun ends() = FloatArray(textures.size * 2) { textures[it / 2].let { texture -> if (it % 2 == 0) texture.transformU(1.0f) else texture.transformV(1.0f) } }

    private fun refresh() {
        val ids = IntArray(textures.size) { textures[it].shaderId }
        val ends = ends()
        val data = data.copyOf()
        for (quad in slots.indices) {
            val slot = slots[quad]
            val id = ids[slot].buffer()
            val u = ends[slot * 2] / baked[slot * 2]
            val v = ends[slot * 2 + 1] / baked[slot * 2 + 1]
            for (vertex in quad * 4 until quad * 4 + 4) {
                val offset = vertex * SkeletalMesh.SkeletalMeshStruct.floats + UV
                data[offset] *= u
                data[offset + 1] *= v
                data[textureOffset(vertex)] = id
            }
        }
        val replacement = context.createBuffer(primitive, data, index)
        try {
            replacement.init()
        } catch (error: Throwable) {
            Cleanup(error).apply { step(replacement::drop) }.finish()
            throw error
        }
        val previous = buffer
        buffer = replacement
        current = data
        this.ids = ids
        this.ends = ends
        previous.unload()
    }

    private fun textureOffset(vertex: Int) = (vertex + 1) * SkeletalMesh.SkeletalMeshStruct.floats - 1

    private companion object {
        /** The coordinates follow the position */
        const val UV = Vec3f.LENGTH
    }
}
