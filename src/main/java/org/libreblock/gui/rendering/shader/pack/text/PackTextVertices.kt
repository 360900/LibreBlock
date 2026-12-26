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

package org.libreblock.gui.rendering.shader.pack.text

import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.font.renderer.code.TextureGlyph
import org.libreblock.gui.rendering.shader.pack.PackInput
import org.libreblock.gui.rendering.shader.pack.PackInputType
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds

/** A growing list of text vertices as the shaders of resource packs read them */
class PackTextVertices(quads: Int = 16) {
    var data = IntArray(quads * 4 * INTS)
        private set
    private var size = 0
    val quads get() = size / (4 * INTS)

    fun clear() {
        size = 0
    }

    /** [color] is RGBA from the highest to the lowest byte, [light] sixteen times the block light in the lower and the sky light in the upper half */
    fun add(x: Float, y: Float, z: Float, u: Float, v: Float, color: Int, light: Int) {
        if (size + INTS > data.size) data = data.copyOf(data.size * 2)
        data[size++] = x.toRawBits()
        data[size++] = y.toRawBits()
        data[size++] = z.toRawBits()
        data[size++] = u.toRawBits()
        data[size++] = v.toRawBits()
        data[size++] = Integer.reverseBytes(color)
        data[size++] = light
    }

    companion object {
        const val INTS = 7
        const val STRIDE = INTS * Int.SIZE_BYTES
        val POSITION = PackInput("Position", PackInputType.VEC3, 0)
        val UV = PackInput("UV0", PackInputType.VEC2, 12)
        val COLOR = PackInput("Color", PackInputType.VEC4, 20, normalized = true)
        val LIGHT = PackInput("UV2", PackInputType.IVEC2, 24)
    }
}

/** The corner a quad starts with: glyphs go from the top left one down, rectangles from the bottom left one to the right */
class PackTextCorners(private val context: RenderContext) {
    private val glyph: TextureGlyph? = context.font.whiteGlyph
    private val white = context.textures.whiteTexture.texture

    /** Whether a quad of texture [id] whose first vertex is at ([u], [v]) is an underline, a strikethrough or a background */
    fun rectangle(id: Int, u: Float, v: Float): Boolean {
        if (id == white.shaderId) return true
        val glyph = glyph ?: return false
        return id == glyph.texture.shaderId && u in glyph.uvStart.x..glyph.uvEnd.x && v in glyph.uvStart.y..glyph.uvEnd.y
    }

    /** Whether texture [id] is a glyph page */
    fun page(id: Int) = context.textures.font.units and (1 shl ShaderTextureIds.array(id)) != 0

    companion object {
        /** For quads that go from the top left corner to the right */
        val CLOCKWISE_GLYPH = intArrayOf(0, 3, 2, 1)
        val CLOCKWISE_RECTANGLE = intArrayOf(3, 2, 1, 0)

        /** For quads that go from the top left corner down */
        internal val TOP_GLYPH = intArrayOf(0, 1, 2, 3)
        internal val TOP_RECTANGLE = intArrayOf(1, 2, 3, 0)

        /** For quads that go from the bottom left corner to the right */
        internal val BOTTOM_GLYPH = intArrayOf(3, 0, 1, 2)
        internal val BOTTOM_RECTANGLE = intArrayOf(0, 1, 2, 3)
    }
}

/** World text before its pose: [data] holds [FLOATS] floats per vertex (position, uv, texture id and RGBA colour bits), [runs] the quads that share a page, in order */
class PackTextQuads(val data: FloatArray, val runs: List<Run>) {

    class Run(val page: Int, val first: Int, var quads: Int)

    class Builder(context: RenderContext, private val glyph: IntArray, private val rectangle: IntArray, private val pages: Boolean = false) {
        private val corners = PackTextCorners(context)
        private val runs = ArrayList<Run>()

        /** Turns every quad of [data] to start with the right corner; with [pages] only those on glyph pages */
        fun build(data: FloatArray): PackTextQuads {
            val output = FloatArray(data.size)
            for (quad in 0 until data.size / (4 * FLOATS)) {
                val start = quad * 4 * FLOATS
                val page = data[start + TEXTURE].toRawBits()
                val rectangle = corners.rectangle(page, data[start + 3], data[start + 4]) || (pages && !corners.page(page))
                val order = if (rectangle) this.rectangle else glyph
                for ((index, corner) in order.withIndex()) data.copyInto(output, start + index * FLOATS, start + corner * FLOATS, start + (corner + 1) * FLOATS)
                val last = runs.lastOrNull()
                if (last?.page == page) last.quads++ else runs += Run(page, quad, 1)
            }
            return PackTextQuads(output, runs)
        }
    }

    companion object {
        const val FLOATS = 7
        const val TEXTURE = 5
        const val COLOR = 6
    }
}
