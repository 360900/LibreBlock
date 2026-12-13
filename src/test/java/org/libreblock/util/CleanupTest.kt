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

package org.libreblock.util

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows

class CleanupTest {

    @Test
    fun `the cause is thrown with every failed step suppressed, after all steps ran`() {
        val cause = IllegalStateException("load failed")
        val first = UninitializedPropertyAccessException("camera")
        val second = IllegalArgumentException("unload")
        val ran = ArrayList<Int>()
        val cleanup = Cleanup(cause)
        cleanup.step { ran += 1; throw first }
        cleanup.step { ran += 2 }
        cleanup.step { ran += 3; throw second }
        cleanup.step { ran += 4; throw cause }
        assertSame(cause, assertThrows<IllegalStateException> { cleanup.finish() })
        assertEquals(listOf(1, 2, 3, 4), ran)
        assertEquals(listOf(first, second), cause.suppressed.toList())
    }

    @Test
    fun `without a cause the first failure is thrown`() {
        val first = IllegalStateException("first")
        val second = IllegalStateException("second")
        val cleanup = Cleanup()
        cleanup.step { throw first }
        cleanup.step { throw second }
        assertSame(first, assertThrows<IllegalStateException> { cleanup.finish() })
        assertEquals(listOf(second), first.suppressed.toList())
        assertDoesNotThrow { Cleanup().apply { step {} }.finish() }
    }
}
