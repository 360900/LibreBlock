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

import org.libreblock.gui.rendering.chunk.entities.model.CodeModelEmitter
import org.libreblock.gui.rendering.gui.gui.screen.container.EnchantmentScreen.Companion.bookMatrix
import org.libreblock.gui.rendering.gui.gui.screen.container.EnchantmentScreen.Companion.bookOpenness
import org.libreblock.gui.rendering.gui.gui.screen.container.EnchantmentScreen.Companion.bookPartial
import org.libreblock.gui.rendering.gui.gui.screen.container.EnchantmentScreen.Companion.bookTarget
import org.libreblock.gui.rendering.gui.gui.screen.container.EnchantmentScreen.Companion.pageFlip
import kotlin.test.Test
import kotlin.test.assertEquals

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
}
