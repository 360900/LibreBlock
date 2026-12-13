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

package org.libreblock.data.world.container

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.container.palette.ArraySectionStorage
import org.libreblock.data.world.positions.InSectionPosition

/** An all-air section set without an array of nulls ends in the same state as one set with it. */
class SectionEmptyTest {

    private class Values : SectionDataProvider<Int>(null, true) {
        var recalculated = 0
        override fun create() = ArraySectionStorage(arrayOfNulls<Int>(ChunkSize.BLOCKS_PER_SECTION))
        override fun recalculate() {
            super.recalculate()
            recalculated++
        }
    }

    private fun filled() = Values().apply {
        setData(arrayOfNulls<Int>(ChunkSize.BLOCKS_PER_SECTION).also { it[InSectionPosition(3, 4, 5).index] = 1; it[InSectionPosition(9, 10, 11).index] = 2 })
        recalculated = 0
    }

    private fun assertSameState(actual: Values, expected: Values) {
        assertEquals(expected.count, actual.count)
        assertEquals(expected.isEmpty, actual.isEmpty)
        assertEquals(expected.minPosition, actual.minPosition)
        assertEquals(expected.maxPosition, actual.maxPosition)
        assertEquals(expected.recalculated, actual.recalculated)
        for (index in 0 until ChunkSize.BLOCKS_PER_SECTION) assertEquals(expected[InSectionPosition(index)], actual[InSectionPosition(index)])
    }

    @Test
    fun `empty after blocks`() {
        val expected = filled().apply { setData(arrayOfNulls(ChunkSize.BLOCKS_PER_SECTION)) }
        val actual = filled().apply { setEmpty() }
        assertSameState(actual, expected)
        assertTrue(actual.isEmpty)
        assertNull(actual[InSectionPosition(3, 4, 5)])
    }

    @Test
    fun `empty when new`() {
        assertSameState(Values().apply { setEmpty() }, Values().apply { setData(arrayOfNulls(ChunkSize.BLOCKS_PER_SECTION)) })
    }

    @Test
    fun `blocks set after empty`() {
        val actual = filled().apply { setEmpty(); this[1, 2, 3] = 5 }
        val expected = filled().apply { setData(arrayOfNulls(ChunkSize.BLOCKS_PER_SECTION)); this[1, 2, 3] = 5 }
        assertSameState(actual, expected)
        assertEquals(1, actual.count)
    }
}
