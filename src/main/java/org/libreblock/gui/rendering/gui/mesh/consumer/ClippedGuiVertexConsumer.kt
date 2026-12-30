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
import org.libreblock.gui.rendering.glint.ItemGlint
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GuiMeshBuilder
import org.libreblock.gui.rendering.shader.pack.text.PackGuiMesh
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import kotlin.math.floor

/**
 * A GUI scissor: everything drawn is cut to the rectangle (x0, y0)..(x1, y1) in GUI pixels, texture coordinates cut in proportion.
 * Use [scissor] to nest scissors; a nested one is intersected with the active one (ui/widgets statements 29 and 73).
 */
class ClippedGuiVertexConsumer(
    val parent: GuiVertexConsumer,
    val x0: Float,
    val y0: Float,
    val x1: Float,
    val y1: Float,
) : GuiVertexConsumer {

    override fun ensureSize(primitives: Int) = parent.ensureSize(primitives)

    /** The cached consumer below the scissor, which children can add their own caches to through [add] */
    val cached: CachedGuiVertexConsumer? = parent as? CachedGuiVertexConsumer ?: (parent as? ClippedGuiVertexConsumer)?.cached

    /** The rectangle drawn into in GUI pixels: the scissor rounded to framebuffer pixels when the target has them, null when it covers none. */
    private val bounds: FloatArray? = cached?.framebuffer.let { if (it == null) floatArrayOf(x0, y0, x1, y1) else framebufferRect(x0, y0, x1, y1, it.x / (2.0f * cached!!.halfSize.x), it) }

    /** Appends the quads of a child's [cache], cut to the scissor in mesh space */
    fun add(cache: CachedGuiVertexConsumer) {
        val target = cached?.data ?: return
        val bounds = bounds ?: return
        cached.held.add(cache.held)
        val data = cache.data.toArray()
        val half = cache.halfSize
        val stride = GuiMeshBuilder.GUIMeshStruct.floats
        val left = bounds[0] / half.x - 1.0f
        val right = bounds[2] / half.x - 1.0f
        val bottom = 1.0f - bounds[3] / half.y
        val top = 1.0f - bounds[1] / half.y
        for (quad in 0..data.size - QUAD * stride step QUAD * stride) {
            val texture = data[quad + 4]
            val textureBits = texture.toRawBits()
            if (textureBits and PackGuiMesh.TEXT == PackGuiMesh.TEXT) {
                if (textureBits != PackGuiMesh.SCISSOR) cached.scissorText(bounds)
                target.add(data, quad, QUAD * stride)
                continue
            }
            val packedFoilUV = (textureBits and ItemGlint.SPECIAL) != 0 && (textureBits and ItemGlint.OVERLAY) != 0
            var polygon = List(QUAD) {
                val vertex = quad + it * stride
                if (packedFoilUV) {
                    val tint = data[vertex + 5].toRawBits()
                    floatArrayOf(data[vertex], data[vertex + 1], data[vertex + 2], data[vertex + 3], foilU(tint), foilV(tint))
                } else {
                    floatArrayOf(data[vertex], data[vertex + 1], data[vertex + 2], data[vertex + 3])
                }
            }
            if (polygon.all { it[0] in left..right && it[1] in bottom..top }) {
                target.add(data, quad, QUAD * stride)
                continue
            }
            polygon = cut(cut(cut(cut(polygon, 0, left, 1.0f), 0, right, -1.0f), 1, bottom, 1.0f), 1, top, -1.0f)
            for (index in 1 until polygon.size - 1 step 2) {
                for (corner in intArrayOf(0, index, index + 1, minOf(index + 2, polygon.size - 1))) {
                    val vertex = polygon[corner]
                    val tint = if (packedFoilUV) Float.fromBits(CachedGuiVertexConsumer.packSpecialUV(vertex[4], vertex[5]).rgba) else data[quad + 5]
                    target.add(vertex[0], vertex[1], vertex[2], vertex[3], texture, tint)
                }
            }
        }
    }

    /** Low 16 bits of a packed foil UV tint as a signed fixed-point float. */
    private fun foilU(bits: Int) = (bits and 0xFFFF).toShort().toFloat() / 65536.0f

    /** High 16 bits of a packed foil UV tint as a signed fixed-point float. */
    private fun foilV(bits: Int) = ((bits ushr 16) and 0xFFFF).toShort().toFloat() / 65536.0f

    override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?, glintUV: FloatArray?) {
        val (left, top, right, bottom) = bounds ?: return
        if (PackGuiMesh.marked(texture)) {
            cached?.scissorText(bounds)
            return parent.addQuad(positions, uv, texture, tint, options, glintUV)
        }
        if ((positions.indices step 2).all { positions[it] in left..right && positions[it + 1] in top..bottom }) return parent.addQuad(positions, uv, texture, tint, options, glintUV)
        var polygon = List(positions.size / 2) { floatArrayOf(positions[it * 2], positions[it * 2 + 1], uv[it].u, uv[it].v, glintUV?.get(it * 2) ?: 0.0f, glintUV?.get(it * 2 + 1) ?: 0.0f) }
        polygon = cut(cut(cut(cut(polygon, 0, left, 1.0f), 0, right, -1.0f), 1, top, 1.0f), 1, bottom, -1.0f)
        for (index in 1 until polygon.size - 1 step 2) {
            val corners = intArrayOf(0, index, index + 1, minOf(index + 2, polygon.size - 1))
            val clipped = FloatArray(positions.size)
            val clippedUV = PackedUVArray()
            val clippedGlint = glintUV?.let { FloatArray(positions.size) }
            for ((corner, vertex) in corners.withIndex()) {
                clipped[corner * 2] = polygon[vertex][0]
                clipped[corner * 2 + 1] = polygon[vertex][1]
                clippedUV[corner] = PackedUV(polygon[vertex][2], polygon[vertex][3])
                if (clippedGlint != null) { clippedGlint[corner * 2] = polygon[vertex][4]; clippedGlint[corner * 2 + 1] = polygon[vertex][5] }
            }
            parent.addQuad(clipped, clippedUV, texture, tint, options, clippedGlint)
        }
    }

    /** One step of polygon clipping: keeps the side of [limit] on [axis] where (value − limit) × [sign] ≥ 0 */
    private fun cut(polygon: List<FloatArray>, axis: Int, limit: Float, sign: Float): List<FloatArray> {
        fun inside(vertex: FloatArray) = (vertex[axis] - limit) * sign >= 0.0f
        fun between(from: FloatArray, to: FloatArray): FloatArray {
            val t = (limit - from[axis]) / (to[axis] - from[axis])
            return FloatArray(from.size) { from[it] + (to[it] - from[it]) * t }
        }
        val output = ArrayList<FloatArray>(polygon.size + 2)
        fun push(vertex: FloatArray) {
            if (output.lastOrNull()?.contentEquals(vertex) != true) output += vertex
        }
        for ((index, vertex) in polygon.withIndex()) {
            val previous = polygon[(index + polygon.size - 1) % polygon.size]
            if (inside(vertex) != inside(previous)) push(between(previous, vertex))
            if (inside(vertex)) push(vertex)
        }
        if (output.size > 1 && output.first().contentEquals(output.last())) output.removeAt(output.lastIndex)
        return output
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
        if (cached?.marked == true) {
            cached.scissorText(bounds ?: return)
            return parent.addChar(start, end, texture, uvStart, uvEnd, topShift, bottomShift, tint, options)
        }
        val clipped = clip(start.x, start.y, end.x, end.y, uvStart.x, uvStart.y, uvEnd.x, uvEnd.y) ?: return
        fun shift(y: Float) = if (end.y == start.y) topShift else topShift + (bottomShift - topShift) * (y - start.y) / (end.y - start.y)
        parent.addChar(Vec2f(clipped[0], clipped[1]), Vec2f(clipped[2], clipped[3]), texture, Vec2f(clipped[4], clipped[5]), Vec2f(clipped[6], clipped[7]), shift(clipped[1]), shift(clipped[3]), tint, options)
    }

    private fun clip(sx: Float, sy: Float, ex: Float, ey: Float, u0: Float, v0: Float, u1: Float, v1: Float): FloatArray? {
        val bounds = bounds ?: return null
        val left = maxOf(minOf(sx, ex), bounds[0])
        val right = minOf(maxOf(sx, ex), bounds[2])
        val top = maxOf(minOf(sy, ey), bounds[1])
        val bottom = minOf(maxOf(sy, ey), bounds[3])
        if (left >= right || top >= bottom) return null
        fun u(x: Float) = if (ex == sx) u0 else u0 + (u1 - u0) * (x - sx) / (ex - sx)
        fun v(y: Float) = if (ey == sy) v0 else v0 + (v1 - v0) * (y - sy) / (ey - sy)
        val nsx = if (sx <= ex) left else right
        val nex = if (sx <= ex) right else left
        val nsy = if (sy <= ey) top else bottom
        val ney = if (sy <= ey) bottom else top
        return floatArrayOf(nsx, nsy, nex, ney, u(nsx), v(nsy), u(nex), v(ney))
    }

    companion object {
        private const val QUAD = 4

        /**
         * The GUI scissor ([left], [top])..([right], [bottom]) in GUI pixels as the framebuffer scissor covers it, in GUI pixels again (rendering/shaders-core):
         * left = floor(left × scale), top = top × scale, right and bottom clamped to the [framebuffer], width and height floored, the scissor's bottom at floor(bottom).
         * Null when the width or height is 0, which skips the draw.
         */
        fun framebufferRect(left: Float, top: Float, right: Float, bottom: Float, scale: Float, framebuffer: Vec2f): FloatArray? {
            val x = floor(left * scale)
            val y = top * scale
            val r = minOf(right * scale, framebuffer.x)
            val b = minOf(bottom * scale, framebuffer.y)
            val width = maxOf(0.0f, floor(r - x))
            val height = maxOf(0.0f, floor(b - y))
            if (width == 0.0f || height == 0.0f) return null
            val end = floor(b)
            return floatArrayOf(x / scale, (end - height) / scale, (x + width) / scale, end / scale)
        }

        /** Draws only inside (x0, y0)..(x1, y1), intersected with the scissor of this consumer if it has one */
        fun GuiVertexConsumer.scissor(x0: Float, y0: Float, x1: Float, y1: Float): ClippedGuiVertexConsumer {
            if (this !is ClippedGuiVertexConsumer) return ClippedGuiVertexConsumer(this, x0, y0, x1, y1)
            return ClippedGuiVertexConsumer(parent, maxOf(x0, this.x0), maxOf(y0, this.y0), minOf(x1, this.x1), minOf(y1, this.y1))
        }
    }
}
