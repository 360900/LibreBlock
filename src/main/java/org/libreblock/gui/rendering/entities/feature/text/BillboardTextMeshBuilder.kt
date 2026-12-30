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

package org.libreblock.gui.rendering.entities.feature.text

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer
import org.libreblock.gui.rendering.shader.pack.text.PackTextCorners
import org.libreblock.gui.rendering.shader.pack.text.PackTextQuads
import org.libreblock.gui.rendering.system.base.MeshUtil.buffer
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.builder.quad.QuadMeshBuilder
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct

/** Text quads in text pixels multiplied by [scale]. */
class BillboardTextMeshBuilder(context: RenderContext, val scale: Float = SCALE) : QuadMeshBuilder(context, BillboardTextMeshStruct), CharVertexConsumer {
    private val runs = ArrayList<WorldTextMesh.Run>()
    private val indicesPerQuad = if (remap) 2 * PrimitiveTypes.TRIANGLE.vertices else PrimitiveTypes.QUAD.vertices
    var z = 0.0f
        private set

    override fun layer(z: Float) {
        this.z = z
    }

    inline fun addVertex(x: Float, y: Float, u: Float, v: Float, texture: ShaderTexture, tint: RGBAColor) = data.add(
        x * scale, y * scale, z * scale,
        u, v,
        texture.shaderId.buffer(),
        tint.rgba.buffer(),
    )

    override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) {
        // uv is already pretransformed
        held.add(texture)

        addVertex(start.x + topShift, start.y, uvStart.x, uvStart.y, texture, tint)
        addVertex(start.x + bottomShift, end.y, uvStart.x, uvEnd.y, texture, tint)
        addVertex(end.x + bottomShift, end.y, uvEnd.x, uvEnd.y, texture, tint)
        addVertex(end.x + topShift, start.y, uvEnd.x, uvStart.y, texture, tint)

        addIndexQuad(false, true)
        addRun(texture)
    }

    inline fun addVertex(x: Float, y: Float, tint: RGBAColor) = data.add(
        x * scale, y * scale, z * scale,
        0.0f, 0.0f,
        context.textures.whiteTexture.texture.shaderId.buffer(),
        tint.rgba.buffer(),
    )

    override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) {
        addVertex(start.x, start.y, tint)
        addVertex(start.x, end.y, tint)
        addVertex(end.x, end.y, tint)
        addVertex(end.x, start.y, tint)

        addIndexQuad(false, true)
        addRun(context.textures.whiteTexture.texture)
    }

    private fun addRun(texture: ShaderTexture) {
        val page = texture.shaderId
        val last = runs.lastOrNull()
        if (last?.page == page) {
            runs[runs.lastIndex] = last.copy(count = last.count + indicesPerQuad)
        } else {
            runs += WorldTextMesh.Run(page, if (last == null) 0 else last.first + last.count, indicesPerQuad)
        }
    }

    override fun bake(): WorldTextMesh {
        val pack = if (context.packText == null) null else PackTextQuads.Builder(context, PackTextCorners.TOP_GLYPH, PackTextCorners.TOP_RECTANGLE).build(data.toArray())
        return WorldTextMesh(createVertexBuffer(), runs, pack)
    }


    data class BillboardTextMeshStruct(
        val position: Vec3f,
        val uv: Vec2f,
        val texture: ShaderTexture,
        val tint: RGBAColor,
    ) {
        companion object : MeshStruct(BillboardTextMeshStruct::class)
    }

    companion object {
        const val SCALE = 0.02f
    }
}
