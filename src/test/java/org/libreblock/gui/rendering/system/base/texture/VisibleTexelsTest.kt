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

package org.libreblock.gui.rendering.system.base.texture

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.texture.VisibleTexels
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VisibleTexelsTest {

    /** A 64 by 64 image whose only visible texels are [texels] with the given alpha. */
    private fun image(vararg texels: Triple<Int, Int, Int>) = RGBA8Buffer(Vec2i(64, 64)).apply {
        for (y in 0 until 64) for (x in 0 until 64) setRGBA(x, y, 255, 255, 255, 0)
        for ((x, y, alpha) in texels) setRGBA(x, y, 0, 0, 0, alpha)
    }

    private fun VisibleTexels.blank(x0: Int, y0: Int, x1: Int, y1: Int) = blank(x0 / 64.0f, y0 / 64.0f, x1 / 64.0f, y1 / 64.0f)

    @Test
    fun `a part is blank up to its edges`() {
        val visible = assertNotNull(VisibleTexels.of(image(Triple(20, 10, 255))))
        assertTrue(visible.blank(0, 0, 20, 64))
        assertTrue(visible.blank(21, 0, 64, 64))
        assertTrue(visible.blank(0, 0, 64, 10))
        assertTrue(visible.blank(0, 11, 64, 64))
        assertFalse(visible.blank(20, 10, 21, 11))
        assertFalse(visible.blank(0, 0, 64, 64))
        assertFalse(visible.blank(21, 11, 20, 10)) // mirrored
    }

    @Test
    fun `faint texels show`() {
        assertFalse(assertNotNull(VisibleTexels.of(image(Triple(5, 5, 1)))).blank(4, 4, 8, 8))
    }

    @Test
    fun `packed coordinates keep their texels`() {
        val visible = assertNotNull(VisibleTexels.of(image(Triple(19, 8, 255), Triple(28, 8, 255), Triple(20, 7, 255), Triple(20, 20, 255))))
        val start = PackedUV(20 / 64.0f, 8 / 64.0f)
        val end = PackedUV(28 / 64.0f, 20 / 64.0f)
        assertTrue(visible.blank(start.u, start.v, end.u, end.v))
    }

    @Test
    fun `parts without area or outside of the texture are not blank`() {
        val visible = assertNotNull(VisibleTexels.of(image()))
        assertFalse(visible.blank(4, 4, 4, 8))
        assertFalse(visible.blank(60, 4, 68, 8))
        assertFalse(visible.blank(-4, 4, 4, 8))
        assertFalse(visible.blank(Float.NaN, 0.0f, 1.0f, 1.0f))
    }

    @Test
    fun `only full alpha is opaque`() {
        val image = image(Triple(10, 10, 255), Triple(11, 10, 255), Triple(10, 11, 255), Triple(11, 11, 254))
        val visible = assertNotNull(VisibleTexels.of(image))
        fun opaque(x0: Int, y0: Int, x1: Int, y1: Int) = visible.opaque(x0 / 64.0f, y0 / 64.0f, x1 / 64.0f, y1 / 64.0f)
        assertTrue(opaque(10, 10, 12, 11))
        assertTrue(opaque(10, 10, 11, 12))
        assertFalse(opaque(10, 10, 12, 12))
        assertFalse(opaque(9, 10, 12, 11))
        assertFalse(opaque(10, 10, 10, 11))
    }

    @Test
    fun `large images are not looked at`() {
        assertNull(VisibleTexels.of(RGBA8Buffer(Vec2i(1024, 512))))
    }
}
