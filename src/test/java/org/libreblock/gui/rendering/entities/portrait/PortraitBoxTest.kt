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

package org.libreblock.gui.rendering.entities.portrait

import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import java.lang.reflect.Proxy
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PortraitBoxTest {

    /** The faces of the box from -[size] to [size], in the order -x, +x, -y, +y, -z, +z; [flip] reverses their winding. */
    private fun faces(size: FloatArray, flip: Boolean = false, shift: Float = 0.0f): List<FloatArray> = List(6) { face ->
        val axis = face / 2
        val corners = listOf(Pair(-1, -1), Pair(1, -1), Pair(1, 1), Pair(-1, 1)).let { if (flip) it.reversed() else it }
        corners.flatMap { (a, b) ->
            val point = FloatArray(3)
            point[axis] = if (face % 2 == 0) -size[axis] else size[axis]
            point[(axis + 1) % 3] = a * size[(axis + 1) % 3]
            point[(axis + 2) % 3] = b * size[(axis + 2) % 3]
            point.map { it + shift }
        }.toFloatArray()
    }

    private val all = BooleanArray(6) { true }

    /** The face through which a ray from [point] in the direction [view] leaves the box from -[size] to [size]. */
    private fun exit(point: FloatArray, view: FloatArray, size: FloatArray): Int {
        val axis = (0 until 3).filter { view[it] != 0.0f }.minBy { ((if (view[it] > 0.0f) size[it] else -size[it]) - point[it]) / view[it] }
        return axis * 2 + if (view[axis] > 0.0f) 1 else 0
    }

    @Test
    fun `every hidden point lies behind an opaque face`() {
        val random = Random(3)
        var hidden = 0
        repeat(2000) {
            val size = FloatArray(3) { 0.1f + random.nextFloat() }
            val view = FloatArray(3) { random.nextFloat() * 2.0f - 1.0f }
            val opaque = BooleanArray(6) { random.nextInt(4) != 0 }
            val faces = faces(size, random.nextBoolean())
            val box = assertNotNull(PortraitBox.of(faces, opaque))
            if (!box.hides(view[0], view[1], view[2])) return@repeat
            for ((face, corners) in faces.withIndex()) {
                if (!box.away(face, view[0], view[1], view[2])) continue
                val a = random.nextFloat()
                val b = random.nextFloat()
                val point = FloatArray(3) { corners[it] + a * (corners[3 + it] - corners[it]) + b * (corners[9 + it] - corners[it]) }
                val seen = exit(point, view, size)
                assertTrue(seen != face)
                assertTrue(opaque[seen])
                hidden++
            }
        }
        assertTrue(hidden > 1000, "$hidden")
    }

    @Test
    fun `the three faces toward the viewer stay`() {
        for (flip in listOf(false, true)) {
            val box = assertNotNull(PortraitBox.of(faces(floatArrayOf(1.0f, 2.0f, 3.0f), flip), all))
            assertEquals(listOf(0, 3, 4), (0 until 6).filter { box.away(it, 0.5f, -0.5f, 0.7f) })
        }
    }

    @Test
    fun `a see-through face matters only toward the viewer or seen from its edge`() {
        val size = floatArrayOf(1.0f, 1.0f, 1.0f)
        val box = assertNotNull(PortraitBox.of(faces(size), BooleanArray(6) { it != 1 }))
        assertFalse(box.hides(0.6f, 0.0f, 0.8f))
        assertTrue(box.hides(-0.6f, 0.0f, 0.8f))
        assertFalse(box.hides(0.0f, 0.0f, 1.0f))
    }

    @Test
    fun `only faces inside of the box are contained`() {
        val box = assertNotNull(PortraitBox.of(faces(floatArrayOf(1.0f, 1.0f, 1.0f)), all))
        assertTrue(faces(floatArrayOf(0.9f, 0.9f, 0.9f)).all(box::contains))
        assertTrue(faces(floatArrayOf(1.0f, 1.0f, 1.0f)).none(box::contains))
        assertFalse(box.contains(faces(floatArrayOf(0.5f, 0.5f, 1.5f))[0]))
        assertTrue(faces(floatArrayOf(0.5f, 0.5f, 0.5f), shift = 5.0f).none(box::contains))
    }

    @Test
    fun `flat and open shapes are no boxes`() {
        assertNull(PortraitBox.of(faces(floatArrayOf(1.0f, 1.0f, 0.0f)), all))
        assertNull(PortraitBox.of(faces(floatArrayOf(1.0f, 1.0f, 1.0f)).dropLast(1), all))
        val open = faces(floatArrayOf(1.0f, 1.0f, 1.0f)).toMutableList()
        open[5] = FloatArray(12) { open[5][it] + if (it % 3 == 0) 0.5f else 0.0f }
        assertNull(PortraitBox.of(open, all))
    }

    @Test
    fun `a portrait leaves out what its boxes hide`() {
        val outer = faces(floatArrayOf(1.0f, 1.0f, 1.0f))
        val inner = faces(floatArrayOf(0.5f, 0.5f, 0.5f))
        fun quads(opaque: BooleanArray): List<EntityPortrait.Quad> {
            val box = PortraitBox.of(outer, opaque)
            return inner.map { EntityPortrait.Quad(it, PackedUVArray(), TEXTURE, -1) } + outer.mapIndexed { face, it -> EntityPortrait.Quad(it, PackedUVArray(), TEXTURE, -1, box = box, face = face) }
        }
        val matrix = GuiPortrait.follow(0, 0, 50, 50, 20.0f, 0.0f, 20.0f)
        val shown = GuiPortrait.shown(quads(all), matrix)
        assertTrue(shown.all { it.positions in outer })
        // the front (-z) is seen, the back is not
        assertTrue(shown.any { it.positions === outer[4] })
        assertFalse(shown.any { it.positions === outer[5] })
        assertEquals(12, GuiPortrait.shown(quads(BooleanArray(6) { it != 4 }), matrix).size)
    }

    private companion object {
        val TEXTURE = Proxy.newProxyInstance(ShaderTexture::class.java.classLoader, arrayOf(ShaderTexture::class.java)) { _, method, _ -> if (method.name == "getTransparency") TextureTransparencies.OPAQUE else 0 } as ShaderTexture
    }
}
