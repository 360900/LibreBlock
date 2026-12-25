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

package org.libreblock.util.collections.floats

import de.bixilon.kutil.collections.primitive.floats.HeapFloatList
import org.junit.jupiter.api.Test
import org.libreblock.util.collections.floats.FloatListUtil.sameBits
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FloatBitsTest {
    private fun list(vararg bits: Int) = HeapFloatList(8).apply { for (value in bits) add(Float.fromBits(value)) }

    @Test
    fun `lists are equal by their bits`() {
        assertTrue(list().sameBits(list()))
        assertTrue(list(1, -1).sameBits(list(1, -1)))
        assertFalse(list(1, -1).sameBits(list(1, -2)))
        assertFalse(list(1).sameBits(list(1, 1)))
    }
}
