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

package org.libreblock.gui.rendering.gui.mesh

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.collections.primitive.floats.FloatList
import de.bixilon.kutil.collections.primitive.ints.IntList
import de.bixilon.kutil.exception.Broken
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.mesh.consumer.CachedGuiVertexConsumer
import org.libreblock.gui.rendering.shader.pack.text.PackGuiMesh
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.texture.dynamic.HeldTextures
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.builder.quad.IndexUtil
import org.libreblock.gui.rendering.util.mesh.builder.quad.QuadMeshBuilder
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct

class GuiMeshBuilder(
    context: RenderContext,
    override val halfSize: Vec2f,
    data: FloatList,
    index: IntList,
    /** Whether [data] is what a cache keeps, which the next drawing clears itself */
    kept: Boolean = false,
    held: HeldTextures = HeldTextures(),
) : QuadMeshBuilder(context, GUIMeshStruct, 0, data = data, index = index, held = held), CachedGuiVertexConsumer {
    override val white = context.textures.whiteTexture.texture
    override val framebuffer: Vec2f get() = Vec2f(context.window.size)
    override val marked get() = context.packText != null
    private val floatsPerQuad = PrimitiveTypes.QUAD.vertices * struct.floats
    private val indicesPerQuad = if (remap) 2 * PrimitiveTypes.TRIANGLE.vertices else PrimitiveTypes.QUAD.vertices
    private val quadCount get() = data.size / floatsPerQuad

    init {
        if (!kept) this.data.clear()
    }

    override val reused get() = true

    override fun addIndexQuad(front: Boolean, reverse: Boolean) = Broken("Who dares?")

    override fun bake(): Mesh {
        val native = data.toUnsafeNativeBuffer()
        if (context.packText != null) {
            val array = data.toArray()
            val pack = PackGuiMesh.Builder(context, halfSize, framebuffer, indicesPerQuad).build(array) { index, value -> if (native != null) native.put(index, value) else array[index] = value }
            if (pack != null) {
                if (native == null) {
                    data.clear()
                    data.add(array)
                }
                return pack(createVertexBuffer())
            }
        }
        val array = if (native == null) data.toArray() else null
        val splitArrays = context.system.softwareRasterizer
        val gui = if (splitArrays) context.renderer[GUIRenderer] else null
        val runs = GuiMesh.runs(quadCount, indicesPerQuad, splitArrays, splitSpecial = gui?.basicShader != null) {
            val index = it * floatsPerQuad + TEXTURE_OFFSET
            (native?.get(index) ?: array!![index]).toRawBits()
        }
        val buffer = createVertexBuffer()
        return GuiMesh(buffer, context.system, runs, gui)
    }

    fun fixIndex() {
        val quads = quadCount
        val count = quads * indicesPerQuad
        val index = this.index
        if (index.size < count) index.ensureSize(count - index.size)

        val native = index.toUnsafeNativeBuffer()
        if (native != null) {
            native.limit(count)
        } else if (index.size > count) {
            index.clear()
        }

        for (quad in index.size / indicesPerQuad until quads) {
            val offset = quad * PrimitiveTypes.QUAD.vertices
            if (remap) {
                IndexUtil.addTriangleQuad(index, offset, true, false)
            } else {
                IndexUtil.addNativeQuad(index, offset, true, false)
            }
        }
    }

    private companion object {
        const val TEXTURE_OFFSET = 4
    }

    data class GUIMeshStruct(
        val position: Vec2f,
        val uv: Vec2f,
        val texture: ShaderTexture,
        val tint: RGBAColor,
    ) {
        companion object : MeshStruct(GUIMeshStruct::class)
    }
}
