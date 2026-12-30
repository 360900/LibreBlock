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

package org.libreblock.gui.rendering.models.loader

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.assets.pack.PackMemoryError
import org.libreblock.gui.rendering.models.block.state.baked.SoftValue
import java.lang.ref.WeakReference

class ModelBudgetTest {
    private val mebibyte = 1L shl 20

    @Test
    fun `models may take what is free, but not the reserve`() {
        var held = 0L
        val budget = ModelBudget(reserve = 200 * mebibyte, release = {}) { 630 * mebibyte - held }
        fun add(size: Long) {
            held += size * mebibyte
            budget.add(size * mebibyte)
        }
        add(130)
        add(300)
        assertThrows<OutOfMemoryError> { add(1) }
    }

    @Test
    fun `the geometry of the models before does not count`() {
        var soft = 300 * mebibyte
        var held = 0L
        var releases = 0
        val budget = ModelBudget(reserve = 200 * mebibyte, release = { releases++; soft = 0L }) { 730 * mebibyte - held - soft }
        fun fits(size: Long): Boolean {
            held += size * mebibyte
            return try {
                budget.add(size * mebibyte)
                true
            } catch (_: PackMemoryError) {
                false // would end the whole test run
            }
        }
        assertTrue(fits(200))
        assertEquals(0, releases) // it fits beside it
        assertTrue(fits(330))
        assertFalse(fits(1))
        assertEquals(1, releases)
    }

    @Test
    fun `released geometry is made again when it is needed`() {
        var made = 0
        val value = SoftValue { made++; IntArray(4) }
        val first = value.get()
        assertSame(first, value.get())
        SoftValue.release()
        assertNotSame(first, value.get())
        assertEquals(2, made)
    }

    @Test
    fun `the geometry of dropped models is not kept`() {
        fun make(): WeakReference<IntArray> = WeakReference(SoftValue { IntArray(4) }.get())
        val dropped = make()
        val kept = SoftValue { IntArray(4) }
        val value = kept.get()
        for (attempt in 0 until 50) {
            if (dropped.get() == null) break
            System.gc()
            Thread.sleep(20)
        }
        assertNull(dropped.get())
        assertSame(value, kept.get())
    }

    @Test
    fun `common packs never collect the garbage`() {
        val budget = ModelBudget(reserve = 0L) { throw AssertionError() }
        repeat(127) { budget.add(mebibyte) }
    }

    @Test
    fun `the free memory is asked for once, and nothing is limited without it`() {
        var asked = 0
        val budget = ModelBudget(reserve = 0L) { asked++; null }
        repeat(100) { budget.add(100 * mebibyte) }
        assertEquals(1, asked)
    }
}
