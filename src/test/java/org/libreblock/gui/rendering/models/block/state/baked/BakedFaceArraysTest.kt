/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.models.block.state.baked

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BakedFaceArraysTest {

    @AfterEach
    fun teardown() = BakedFaceArrays.clear()

    @Test
    fun `equal arrays are one instance until cleared`() {
        val first = BakedFaceArrays.intern(floatArrayOf(0.0f, 1.0f, 0.5f))
        assertSame(first, BakedFaceArrays.intern(floatArrayOf(0.0f, 1.0f, 0.5f)))
        assertNotSame(first, BakedFaceArrays.intern(floatArrayOf(0.0f, 1.0f, 0.25f)))
        BakedFaceArrays.clear()
        assertNotSame(first, BakedFaceArrays.intern(floatArrayOf(0.0f, 1.0f, 0.5f)))
    }

    /** Every corner on the 1/16 grid of a block: contentHashCode has 1637 hashes for these 4096 arrays */
    @Test
    fun `block coordinates spread over the hashes`() {
        val hashes = HashSet<Int>()
        for (x in 0 until 16) for (y in 0 until 16) for (z in 0 until 16) hashes += BakedFaceArrays.hash(floatArrayOf(x / 16.0f, y / 16.0f, z / 16.0f, 1.0f, y / 16.0f, z / 16.0f))
        assertTrue(hashes.size > 4090, "${hashes.size} hashes")
    }

    @Test
    fun `arrays are compared bit for bit`() {
        val positive = BakedFaceArrays.intern(floatArrayOf(0.0f))
        assertNotSame(positive, BakedFaceArrays.intern(floatArrayOf(-0.0f)))
        val nan = BakedFaceArrays.intern(floatArrayOf(Float.NaN))
        assertSame(nan, BakedFaceArrays.intern(floatArrayOf(Float.NaN)))
    }
}
