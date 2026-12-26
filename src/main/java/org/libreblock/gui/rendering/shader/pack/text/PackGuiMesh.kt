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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.mesh.GuiBlend
import org.libreblock.gui.rendering.gui.mesh.GuiMesh
import org.libreblock.gui.rendering.gui.mesh.GuiMeshBuilder
import org.libreblock.gui.rendering.shader.pack.PackScissor
import org.libreblock.gui.rendering.system.base.buffer.vertex.VertexBuffer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/** A GUI mesh whose text the shader of a resource pack draws, in order with the other quads; the client's own shader draws it once there is none any more. */
class PackGuiMesh(buffer: VertexBuffer, private val context: RenderContext, runs: List<Run>, val texts: List<Text?>, val vertices: IntArray, private val size: Vec2f) :
    GuiMesh(buffer, context.system, runs, if (context.system.softwareRasterizer) context.renderer[GUIRenderer] else null) {

    /** [quads] quads on [page] from the vertex [first] on, cut to the [scissor] in framebuffer pixels */
    data class Text(val page: Int, val first: Int, val quads: Int, val scissor: PackScissor?)

    override fun draw() {
        val pack = context.packText ?: return super.draw()
        for ((index, run) in runs.withIndex()) {
            val text = texts[index]
            if (text == null || !pack.draw(vertices, text.first, text.quads, text.page, size, text.scissor)) draw(run)
        }
    }

    /** [texture] as the one of a quad of text */
    class Marked(val texture: ShaderTexture) : ShaderTexture by texture {
        override val shaderId get() = texture.shaderId or TEXT
    }

    /** Splits the quads of a GUI mesh into the runs of the GUI shader and those of the text shader */
    class Builder(private val context: RenderContext, private val halfSize: Vec2f, private val framebuffer: Vec2f, private val indicesPerQuad: Int) {
        private val corners = PackTextCorners(context)
        private val vertices = PackTextVertices()
        private val runs = ArrayList<GuiMesh.Run>()
        private val texts = ArrayList<Text?>()
        private var scissor: FloatArray? = null

        /** Null when no quad of [data] is text. [write] replaces a float of it: the GUI shader does not know the marks. */
        fun build(data: FloatArray, write: (index: Int, value: Float) -> Unit): ((VertexBuffer) -> PackGuiMesh)? {
            val splitArrays = context.system.softwareRasterizer
            for (quad in 0 until data.size / QUAD) {
                val start = quad * QUAD
                val id = data[start + TEXTURE].toRawBits()
                if (id and TEXT != TEXT) {
                    val unit = if (splitArrays) ShaderTextureIds.array(id) else -1
                    val special = splitArrays && GuiMesh.special(id)
                    add(GuiMesh.Run(GuiBlend.of(id), unit, quad * indicesPerQuad, indicesPerQuad, special), null)
                    continue
                }
                if (id == SCISSOR) {
                    scissor = intersect(scissor, floatArrayOf(data[start + 2], data[start + 3], data[start + FLOATS + 2], data[start + FLOATS + 3]))
                    for (vertex in 0 until 4) write(start + vertex * FLOATS + TEXTURE, 0.0f) // has no area
                    continue
                }
                val page = id and TEXT.inv()
                for (vertex in 0 until 4) write(start + vertex * FLOATS + TEXTURE, Float.fromBits(page))
                val order = if (corners.rectangle(page, data[start + 2], data[start + 3])) PackTextCorners.CLOCKWISE_RECTANGLE else PackTextCorners.CLOCKWISE_GLYPH
                val first = vertices.quads
                for (corner in order) {
                    val vertex = start + corner * FLOATS
                    vertices.add((data[vertex] + 1.0f) * halfSize.x, (1.0f - data[vertex + 1]) * halfSize.y, 0.0f, data[vertex + 2], data[vertex + 3], data[vertex + 5].toRawBits(), 0)
                }
                val clip = scissor
                scissor = null
                val unit = if (splitArrays) ShaderTextureIds.array(page) else -1
                add(GuiMesh.Run(GuiBlend.NORMAL, unit, quad * indicesPerQuad, indicesPerQuad), Text(page, first * 4, 1, clip?.let { pixels(it, framebuffer.x / (2.0f * halfSize.x), framebuffer) }))
            }
            if (vertices.quads == 0) return null
            return { PackGuiMesh(it, context, runs, texts, vertices.data.copyOf(vertices.quads * 4 * PackTextVertices.INTS), halfSize * 2.0f) }
        }

        private fun add(run: GuiMesh.Run, text: Text?) {
            val last = texts.lastIndex
            if (last >= 0) {
                val previous = texts[last]
                val same = if (text == null || previous == null) text === previous else text.page == previous.page && text.scissor == previous.scissor
                if (same && runs[last].blend == run.blend && runs[last].unit == run.unit && runs[last].special == run.special) {
                    runs[last] = runs[last].copy(count = run.first + run.count - runs[last].first) // only scissors are between them
                    if (previous != null) texts[last] = previous.copy(quads = previous.quads + 1)
                    return
                }
            }
            runs += run
            texts += text
        }
    }

    companion object {
        private val FLOATS = GuiMeshBuilder.GUIMeshStruct.floats
        private val QUAD = FLOATS * 4
        private const val TEXTURE = 4

        /** Marks the texture id of a quad of text, a pair of flags no other quad has */
        const val TEXT = ShaderTextureIds.END_PORTAL or ShaderTextureIds.END_GATEWAY

        /** The texture id of a quad without an area that holds a scissor for the quad of text after it, more than one are intersected */
        const val SCISSOR = TEXT or ShaderTextureIds.FLAT

        fun marked(texture: ShaderTexture) = texture.shaderId and TEXT == TEXT

        /** The rectangles are left, top, right and bottom */
        fun intersect(a: FloatArray?, b: FloatArray) = if (a == null) b else floatArrayOf(maxOf(a[0], b[0]), maxOf(a[1], b[1]), minOf(a[2], b[2]), minOf(a[3], b[3]))

        /** The scissor [bounds] in GUI pixels as the framebuffer has it, at most empty */
        fun pixels(bounds: FloatArray, scale: Float, framebuffer: Vec2f): PackScissor {
            /** Bounds that were rounded to framebuffer pixels before are whole numbers but for the calculation */
            fun pixel(value: Float): Float = (value * scale).let { if (abs(it - it.roundToInt()) < 0.01f) it.roundToInt().toFloat() else it }
            val left = floor(pixel(bounds[0]))
            val top = pixel(bounds[1])
            val right = minOf(pixel(bounds[2]), framebuffer.x)
            val bottom = minOf(pixel(bounds[3]), framebuffer.y)
            val width = maxOf(0.0f, floor(right - left))
            val height = maxOf(0.0f, floor(bottom - top))
            return PackScissor(left.toInt(), (framebuffer.y - floor(bottom)).toInt(), width.toInt(), height.toInt())
        }
    }
}
