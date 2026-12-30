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

package org.libreblock.gui.rendering.gui.mesh.consumer

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.collections.primitive.floats.FloatList
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.glint.GlintTexture.Companion.glint
import org.libreblock.gui.rendering.glint.ItemGlint
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GuiBlend
import org.libreblock.gui.rendering.shader.pack.text.PackGuiMesh
import org.libreblock.gui.rendering.system.base.MeshUtil.buffer
import org.libreblock.gui.rendering.system.base.texture.dynamic.HeldTextures
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray

interface CachedGuiVertexConsumer : GuiVertexConsumer {
    val data: FloatList
    val halfSize: Vec2f
    val white: ShaderTexture

    /** The dynamic textures in [data] */
    val held: HeldTextures

    /** The size in framebuffer pixels of the target, which scissors round to; null to keep them in GUI pixels. */
    val framebuffer: Vec2f? get() = null

    /** Whether the shader of a resource pack draws the quads of text, which are marked for it then ([PackGuiMesh]) */
    val marked: Boolean get() = false

    fun text(texture: ShaderTexture) = if (marked) PackGuiMesh.Marked(texture) else texture

    /** Cuts the next quad of text to [bounds] (left, top, right, bottom) in GUI pixels: it stays whole, as shaders move its corners */
    fun scissorText(bounds: FloatArray) {
        for (vertex in 0 until 4) data.add(0.0f, 0.0f, bounds[if (vertex == 0) 0 else 2], bounds[if (vertex == 0) 1 else 3], PackGuiMesh.SCISSOR.buffer(), 0.0f)
    }

    override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?, glintUV: FloatArray?) {
        held.add(texture)
        val color = options.finalTint(tint)
        val mode = options?.glint ?: 0
        if (glintUV != null && mode and ItemGlint.SPECIAL != 0) {
            val base = texture.glint(mode)
            for (vertex in 0 until 4) {
                addVertex(positions[vertex * Vec2f.LENGTH + 0] / halfSize.x - 1.0f, 1.0f - positions[vertex * Vec2f.LENGTH + 1] / halfSize.y, uv[vertex].u, uv[vertex].v, base, color)
            }
            val overlay = GuiBlend.ADD.texture(GuiBlend.flat(texture.glint(mode or ItemGlint.OVERLAY)))
            for (vertex in 0 until 4) {
                addVertex(
                    positions[vertex * Vec2f.LENGTH + 0] / halfSize.x - 1.0f,
                    1.0f - positions[vertex * Vec2f.LENGTH + 1] / halfSize.y,
                    uv[vertex].u, uv[vertex].v,
                    overlay,
                    packSpecialUV(glintUV[vertex * 2], glintUV[vertex * 2 + 1]),
                )
            }
            return
        }
        val texture = texture.glint(mode)
        for (vertex in 0 until 4) {
            addVertex(positions[vertex * Vec2f.LENGTH + 0] / halfSize.x - 1.0f, 1.0f - positions[vertex * Vec2f.LENGTH + 1] / halfSize.y, uv[vertex].u, uv[vertex].v, texture, color)
        }
    }

    override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) {
        val startX = startX / halfSize.x - 1.0f
        val startY = 1.0f - startY / halfSize.y

        val endX = endX / halfSize.x - 1.0f
        val endY = 1.0f - endY / halfSize.y

        val uvStartX = texture.transformU(uvStartX)
        val uvStartY = texture.transformV(uvStartY)

        val uvEndX = texture.transformU(uvEndX)
        val uvEndY = texture.transformV(uvEndY)


        held.add(texture)
        val color = options.finalTint(tint)
        val texture = texture.glint(options?.glint ?: 0)

        // y is swapped, opengl y starts in the middle, while out logic starts up left
        addVertex(startX, startY, uvStartX, uvStartY, texture, color)
        addVertex(endX, startY, uvEndX, uvStartY, texture, color)
        addVertex(endX, endY, uvEndX, uvEndY, texture, color)
        addVertex(startX, endY, uvStartX, uvEndY, texture, color)
    }

    override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) {
        addQuad(start.x, start.y, end.x, end.y, white, 0.0f, 0.0f, 0.0f, 0.0f, tint, options)
    }

    override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) {
        held.add(texture)
        val texture = text(texture)
        val tint = options.alpha(tint)
        val topShift = topShift / halfSize.x
        val bottomShift = bottomShift / halfSize.x

        val startX = start.x / halfSize.x - 1.0f
        val startY = 1.0f - start.y / halfSize.y

        val endX = end.x / halfSize.x - 1.0f
        val endY = 1.0f - end.y / halfSize.y


        // y is swapped, opengl y starts in the middle, while out logic starts up left
        addVertex(startX + topShift, startY, uvStart.x, uvStart.y, texture, tint)
        addVertex(endX + topShift, startY, uvEnd.x, uvStart.y, texture, tint)
        addVertex(endX + bottomShift, endY, uvEnd.x, uvEnd.y, texture, tint)
        addVertex(startX + bottomShift, endY, uvStart.x, uvEnd.y, texture, tint)
    }

    fun add(cache: CachedGuiVertexConsumer) {
        this.data += cache.data
        held.add(cache.held)
    }


    companion object {

        inline fun CachedGuiVertexConsumer.addVertex(x: Float, y: Float, u: Float, v: Float, texture: ShaderTexture, tint: RGBAColor) = data.add(
            x, y,
            u, v,
            texture.shaderId.buffer(),
            tint.rgba.buffer(),
        )

        /** Packs two special foil UV components into RGBA bits as two signed 16-bit fixed-point numbers (low = u, high = v). */
        fun packSpecialUV(u: Float, v: Float): RGBAColor {
            val packedU = kotlin.math.round(u * 65536.0f).toInt().coerceIn(-32768, 32767)
            val packedV = kotlin.math.round(v * 65536.0f).toInt().coerceIn(-32768, 32767)
            return RGBAColor(((packedV and 0xFFFF) shl 16) or (packedU and 0xFFFF))
        }


        fun GUIVertexOptions?.alpha(tint: RGBAColor) = if (this == null || alpha == 1.0f) tint else tint.with(alpha = tint.alphaf * alpha)

        private fun GUIVertexOptions?.finalTint(tint: RGBAColor): RGBAColor {
            if (this == null) return tint

            var color = tint

            this.tint?.let { color = color.mixRGB(it) }

            if (this.alpha != 1.0f) {
                color = color.with(alpha = color.alphaf * this.alpha)
            }

            return color
        }
    }
}
