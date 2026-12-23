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

package org.libreblock.gui.rendering.gui.gui.screen.container

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelEmitter
import org.libreblock.gui.rendering.entities.portrait.EntityPortrait
import org.libreblock.gui.rendering.entities.portrait.GuiPortrait
import org.libreblock.gui.rendering.gui.gui.screen.container.EnchantmentScreen.Companion.BOOK_X
import org.libreblock.gui.rendering.gui.gui.screen.container.EnchantmentScreen.Companion.BOOK_Y
import org.libreblock.gui.rendering.gui.gui.screen.container.EnchantmentScreen.Companion.bookMatrix
import org.libreblock.gui.rendering.gui.gui.screen.container.EnchantmentScreen.Companion.bookOpenness
import org.libreblock.gui.rendering.gui.gui.screen.container.EnchantmentScreen.Companion.bookPartial
import org.libreblock.gui.rendering.gui.gui.screen.container.EnchantmentScreen.Companion.bookTarget
import org.libreblock.gui.rendering.gui.gui.screen.container.EnchantmentScreen.Companion.pageFlip
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** The enchanting screen book test vectors of spec other/gaps-10, Part 1. */
class EnchantmentBookTest {

    private fun assertNear(expected: Float, actual: Float, message: String? = null) = assertEquals(expected, actual, 0.006f, message)

    /** The image-relative GUI position (x, y) and depth z of the model point at openness [open], the image at (0, 0). */
    private fun place(open: Float, x: Float, y: Float, z: Float) = CodeModelEmitter.transform(bookMatrix(open, 14, 14), x, y, z)

    @Test
    fun `model state`() {
        assertNear(1.25f, bookOpenness(1.0f))
        assertNear(0.1f, pageFlip(0.0f, 0.25f))
        assertNear(0.9f, pageFlip(0.0f, 0.75f))
        assertNear(0.625f, bookOpenness(0.5f))
        assertNear(0.3f, pageFlip(0.125f, 0.25f))
        assertEquals(1.0f, pageFlip(0.125f, 0.75f))
        assertEquals(0.0f, pageFlip(-0.1f, 0.25f))
    }

    @Test
    fun `placement of model points`() {
        place(1.0f, 0.0f, 0.0f, 0.0f).let { assertNear(33.0f, it.x); assertNear(31.0f, it.y) }
        place(1.0f, 0.0f, 0.25f, 0.0f).let { assertNear(33.0f, it.x); assertNear(21.94f, it.y); assertNear(-4.23f, it.z) }
        place(1.0f, 0.25f, 0.0f, 0.0f).let { assertNear(33.0f, it.x); assertNear(26.77f, it.y); assertNear(9.06f, it.z) }
        place(0.0f, 0.0f, 0.0f, 0.0f).let { assertNear(25.0f, it.x); assertNear(30.40f, it.y); assertNear(10.75f, it.z) }
        place(0.0f, 0.25f, 0.0f, 0.0f).let { assertNear(35.0f, it.x); assertNear(30.40f, it.y) }
    }

    @Test
    fun `target and frozen frame`() {
        assertEquals(Pair(114, 93), bookTarget(3))
        val p = bookPartial(runsNormally = false, partial = 0.3f)
        assertEquals(1.0f, p)
        assertNear(0.6f, 0.4f + p * (0.6f - 0.4f))
        assertEquals(0.3f, bookPartial(runsNormally = true, partial = 0.3f))
    }

    private class Face(val index: Int) : ShaderTexture {
        override val shaderId = 0
        override val transparency = TextureTransparencies.OPAQUE
        override fun transformUV(uv: Vec2f) = uv
        override fun transformUV(u: Float, v: Float) = PackedUV(u, v)
        override fun transformU(u: Float) = u
        override fun transformV(v: Float) = v
        override fun transformUV(uv: PackedUV) = uv
    }

    private class Recorder : GuiVertexConsumer {
        val quads = ArrayList<Pair<FloatArray, Int>>()

        override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?, glintUV: FloatArray?) {
            quads += Pair(positions, (texture as Face).index)
        }

        override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) = Unit
        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) = Unit
        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) = Unit
    }

    /** The depth at ([x], [y]) strictly inside the quad with corners (x, y, z) in [points] widened by the barycentric [margin], but at most [MARGIN] pixels, null outside it. */
    private fun depth(points: List<FloatArray>, x: Float, y: Float, margin: Float = 0.0f): Float? {
        for ((b, c) in listOf(Pair(1, 2), Pair(2, 3))) {
            val p = points[0]; val q = points[b]; val r = points[c]
            val area = (q[1] - r[1]) * (p[0] - r[0]) + (r[0] - q[0]) * (p[1] - r[1])
            if (abs(area) < 1.0e-9f) continue
            val l1 = ((q[1] - r[1]) * (x - r[0]) + (r[0] - q[0]) * (y - r[1])) / area
            val l2 = ((r[1] - p[1]) * (x - r[0]) + (p[0] - r[0]) * (y - r[1])) / area
            val l3 = 1.0f - l1 - l2
            fun limit(a: FloatArray, b: FloatArray) = -minOf(margin, MARGIN * hypot(b[0] - a[0], b[1] - a[1]) / abs(area))
            if (l1 > limit(q, r) && l2 > limit(r, p) && l3 > limit(p, q)) return l1 * p[2] + l2 * q[2] + l3 * r[2]
        }
        return null
    }

    /** The book of the screen at [open] and [flip], every quad tagged with its index. */
    private fun book(open: Float, flip: Float) = EnchantmentScreen.bookQuads(open, flip, Face(-1)).mapIndexed { index, quad -> EntityPortrait.Quad(quad.positions, quad.uv, Face(index), quad.color) }

    /** The face drawn last over target pixel ([px], [py]) of the book at GUI scale [SCALE], image at (0, 0). */
    private fun Recorder.top(px: Int, py: Int): Int? {
        val x = BOOK_X * SCALE + px + 0.5f
        val y = BOOK_Y * SCALE + py + 0.5f
        return quads.lastOrNull { (positions, _) -> depth(List(4) { floatArrayOf(positions[it * 2], positions[it * 2 + 1], 0.0f) }, x, y, 1.0e-5f) != null }?.second
    }

    /** The front-facing faces under target pixel ([px], [py]), nearest first, with their depths. */
    private fun nearest(quads: List<EntityPortrait.Quad>, open: Float, px: Int, py: Int): List<Pair<Int, Float>> {
        val matrix = bookMatrix(open, BOOK_X, BOOK_Y)
        val x = BOOK_X * SCALE + px + 0.5f
        val y = BOOK_Y * SCALE + py + 0.5f
        return quads.withIndex().filter { (_, quad) -> GuiPortrait.normal(matrix, quad, cull = true) != null }.mapNotNull { (index, quad) ->
            val points = List(4) { CodeModelEmitter.transform(matrix, quad.positions[it * 3], quad.positions[it * 3 + 1], quad.positions[it * 3 + 2]).let { point -> floatArrayOf(point.x * SCALE, point.y * SCALE, point.z) } }
            depth(points, x, y)?.let { Pair(index, it) }
        }.sortedByDescending { it.second }
    }

    private fun drawn(quads: List<EntityPortrait.Quad>, open: Float) = Recorder().also { EnchantmentScreen.drawBookQuads(quads, open, 0, 0, Vec2f(0.0f, 0.0f), SCALE.toFloat(), it, null) }

    @Test
    fun `overlapping faces show the nearer one where average depth sorting shows the farther`() {
        val quads = book(0.25f, 0.0f)
        val faces = nearest(quads, 0.25f, 66, 11)
        assertTrue(faces.size >= 2 && faces[0].second - faces[1].second > 0.02f, "$faces")
        assertEquals(faces[0].first, drawn(quads, 0.25f).top(66, 11))

        val matrix = bookMatrix(0.25f, BOOK_X, BOOK_Y)
        val averages = faces.associate { (index, _) -> index to (0 until 4).map { CodeModelEmitter.transform(matrix, quads[index].positions[it * 3], quads[index].positions[it * 3 + 1], quads[index].positions[it * 3 + 2]).z }.average() }
        assertNotEquals(faces[0].first, averages.maxByOrNull { it.value }!!.key)
    }

    @Test
    fun `every target pixel of the book shows its nearest front face`() {
        val (width, height) = EnchantmentScreen.bookTarget(SCALE)
        for (open in listOf(0.0f, 0.25f, 0.5f, 0.75f, 1.0f)) for (step in 0 until 10) {
            val flip = step / 10.0f
            val quads = book(open, flip)
            val recorder = drawn(quads, open)
            val matrix = bookMatrix(open, BOOK_X, BOOK_Y)
            val back = quads.indices.filter { GuiPortrait.normal(matrix, quads[it], cull = true) == null }.toSet()
            assertTrue(back.isNotEmpty())
            assertTrue(recorder.quads.none { it.second in back }, "open $open, flip $flip: back faces drawn")
            for (py in 0 until height) for (px in 0 until width) {
                val faces = nearest(quads, open, px, py)
                if (faces.size > 1 && faces[0].second - faces[1].second < 0.02f) continue
                assertEquals(faces.firstOrNull()?.first, recorder.top(px, py), "open $open, flip $flip at target pixel ($px, $py)")
            }
        }
    }

    private companion object {
        const val SCALE = 3
        const val MARGIN = 1.0e-4f
    }
}
