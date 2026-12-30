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

package org.libreblock.gui.rendering.font

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.MVec3f
import de.bixilon.kutil.collections.primitive.floats.FloatList
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.chunk.mesh.ChunkMeshBuilder
import org.libreblock.gui.rendering.font.renderer.component.ChatComponentRenderer
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer
import org.libreblock.gui.rendering.light.ao.AmbientOcclusionUtil
import org.libreblock.gui.rendering.shader.pack.text.PackTextQuads
import org.libreblock.gui.rendering.system.base.MeshUtil.buffer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV


/** Text in a chunk mesh; [pack] gets its vertices as [PackTextQuads] holds them as well. */
class WorldCharConsumer(
    val mesh: ChunkMeshBuilder,
    val transform: Mat4f,
    val light: Int,
    private val pack: FloatList? = null,
) : CharVertexConsumer {
    private val whiteTexture = mesh.context.textures.whiteTexture
    private val transformed = MVec3f() // temporary
    private var z = 1.0f

    override fun layer(z: Float) {
        this.z = 1.0f + z
    }


    private inline fun addVertex(x: Float, y: Float, u: Float, v: Float, texture: ShaderTexture?, tint: RGBAColor) {
        times(this.transform, x / ChatComponentRenderer.TEXT_BLOCK_RESOLUTION, -y / ChatComponentRenderer.TEXT_BLOCK_RESOLUTION, transformed)

        mesh.addVertex(transformed.x, transformed.y, transformed.z, AmbientOcclusionUtil.LEVEL_NONE, PackedUV(u, v), texture ?: whiteTexture.texture, light, tint.rgb())
        pack?.add(transformed.x, transformed.y, transformed.z, u, v, (texture ?: whiteTexture.texture).shaderId.buffer(), RGBAColor(tint.red, tint.green, tint.blue).rgba.buffer())
    }

    override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) {
        // uv is already pretransformed
        mesh.held.add(texture)

        addVertex(start.x + topShift, start.y, uvStart.x, uvStart.y, texture, tint)
        addVertex(end.x + topShift, start.y, uvEnd.x, uvStart.y, texture, tint)
        addVertex(end.x + bottomShift, end.y, uvEnd.x, uvEnd.y, texture, tint)
        addVertex(start.x + bottomShift, end.y, uvStart.x, uvEnd.y, texture, tint)

        mesh.addIndexQuad()
    }


    override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) {
        addVertex(start.x, start.y, 0.0f, 0.0f, null, tint)
        addVertex(end.x, start.y, 0.0f, 0.0f, null, tint)
        addVertex(end.x, end.y, 0.0f, 0.0f, null, tint)
        addVertex(start.x, end.y, 0.0f, 0.0f, null, tint)

        mesh.addIndexQuad()
    }

    private fun times(mat: Mat4f, x: Float, y: Float, result: MVec3f) {
        result.x = mat[0, 0] * x + mat[0, 1] * y + mat[0, 2] * z + mat[0, 3]
        result.y = mat[1, 0] * x + mat[1, 1] * y + mat[1, 2] * z + mat[1, 3]
        result.z = mat[2, 0] * x + mat[2, 1] * y + mat[2, 2] * z + mat[2, 3]
    }
}
