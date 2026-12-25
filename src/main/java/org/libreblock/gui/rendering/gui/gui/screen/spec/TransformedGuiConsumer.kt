/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.spec

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CachedGuiVertexConsumer
import org.libreblock.gui.rendering.gui.mesh.consumer.CachedGuiVertexConsumer.Companion.addVertex
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import kotlin.math.cos
import kotlin.math.sin

/** Maps every GUI vertex through translate(x, y) · rotate(degrees) · scale before handing it to [delegate], as the rotated splash (statement 20). */
class TransformedGuiConsumer(
    private val delegate: CachedGuiVertexConsumer,
    private val x: Float,
    private val y: Float,
    degrees: Float,
    private val scale: Float,
) : CachedGuiVertexConsumer by delegate {
    private val cos = cos(Math.toRadians(degrees.toDouble())).toFloat()
    private val sin = sin(Math.toRadians(degrees.toDouble())).toFloat()

    private fun vertex(px: Float, py: Float, u: Float, v: Float, texture: ShaderTexture, tint: RGBAColor) {
        val gx = x + scale * (px * cos - py * sin)
        val gy = y + scale * (px * sin + py * cos)
        delegate.addVertex(gx / halfSize.x - 1.0f, 1.0f - gy / halfSize.y, u, v, texture, tint)
    }

    private fun tint(tint: RGBAColor, options: GUIVertexOptions?): RGBAColor {
        var color = tint
        options?.tint?.let { color = color.mixRGB(it) }
        if (options != null && options.alpha != 1.0f) color = color.with(alpha = color.alphaf * options.alpha)
        return color
    }

    override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) {
        val color = tint(tint, options)
        val u0 = texture.transformU(uvStartX)
        val v0 = texture.transformV(uvStartY)
        val u1 = texture.transformU(uvEndX)
        val v1 = texture.transformV(uvEndY)
        vertex(startX, startY, u0, v0, texture, color)
        vertex(endX, startY, u1, v0, texture, color)
        vertex(endX, endY, u1, v1, texture, color)
        vertex(startX, endY, u0, v1, texture, color)
    }

    override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) {
        addQuad(start.x, start.y, end.x, end.y, white, 0.0f, 0.0f, 0.0f, 0.0f, tint, options)
    }

    override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) {
        val color = tint(tint, options)
        val texture = text(texture)
        vertex(start.x + topShift, start.y, uvStart.x, uvStart.y, texture, color)
        vertex(end.x + topShift, start.y, uvEnd.x, uvStart.y, texture, color)
        vertex(end.x + bottomShift, end.y, uvEnd.x, uvEnd.y, texture, color)
        vertex(start.x + bottomShift, end.y, uvStart.x, uvEnd.y, texture, color)
    }
}
