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

package org.libreblock.gui.rendering.gui.mesh.consumer

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray

/** Clips axis-aligned quads to the rectangle (x0, y0)..(x1, y1), cutting texture coordinates in proportion; other quads draw only when fully inside. */
class ClippedGuiVertexConsumer(
    val parent: GuiVertexConsumer,
    val x0: Float,
    val y0: Float,
    val x1: Float,
    val y1: Float,
) : GuiVertexConsumer {

    override fun ensureSize(primitives: Int) = parent.ensureSize(primitives)

    override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?) {
        for (index in positions.indices step 2) {
            if (positions[index] < x0 || positions[index] > x1 || positions[index + 1] < y0 || positions[index + 1] > y1) return
        }
        parent.addQuad(positions, uv, texture, tint, options)
    }

    override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) {
        val clipped = clip(startX, startY, endX, endY, uvStartX, uvStartY, uvEndX, uvEndY) ?: return
        parent.addQuad(clipped[0], clipped[1], clipped[2], clipped[3], texture, clipped[4], clipped[5], clipped[6], clipped[7], tint, options)
    }

    override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) {
        val clipped = clip(start.x, start.y, end.x, end.y, 0.0f, 0.0f, 0.0f, 0.0f) ?: return
        parent.addQuad(Vec2f(clipped[0], clipped[1]), Vec2f(clipped[2], clipped[3]), tint, options)
    }

    override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) {
        val clipped = clip(start.x, start.y, end.x, end.y, uvStart.x, uvStart.y, uvEnd.x, uvEnd.y) ?: return
        fun shift(y: Float) = if (end.y == start.y) topShift else topShift + (bottomShift - topShift) * (y - start.y) / (end.y - start.y)
        parent.addChar(Vec2f(clipped[0], clipped[1]), Vec2f(clipped[2], clipped[3]), texture, Vec2f(clipped[4], clipped[5]), Vec2f(clipped[6], clipped[7]), shift(clipped[1]), shift(clipped[3]), tint, options)
    }

    private fun clip(sx: Float, sy: Float, ex: Float, ey: Float, u0: Float, v0: Float, u1: Float, v1: Float): FloatArray? {
        val left = maxOf(minOf(sx, ex), x0)
        val right = minOf(maxOf(sx, ex), x1)
        val top = maxOf(minOf(sy, ey), y0)
        val bottom = minOf(maxOf(sy, ey), y1)
        if (left >= right || top >= bottom) return null
        fun u(x: Float) = if (ex == sx) u0 else u0 + (u1 - u0) * (x - sx) / (ex - sx)
        fun v(y: Float) = if (ey == sy) v0 else v0 + (v1 - v0) * (y - sy) / (ey - sy)
        val nsx = if (sx <= ex) left else right
        val nex = if (sx <= ex) right else left
        val nsy = if (sy <= ey) top else bottom
        val ney = if (sy <= ey) bottom else top
        return floatArrayOf(nsx, nsy, nex, ney, u(nsx), v(nsy), u(nex), v(ney))
    }
}
