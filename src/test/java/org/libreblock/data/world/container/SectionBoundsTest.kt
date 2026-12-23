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
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.container.palette.ArraySectionStorage
import org.libreblock.data.world.container.palette.SectionStorage
import org.libreblock.data.world.positions.InSectionPosition
import kotlin.random.Random

class SectionBoundsTest {
    private var reads = 0

    private inner class Counted(val original: ArraySectionStorage<Int>) : SectionStorage<Int> by original {
        override fun get(index: Int): Int? {
            reads++
            return original[index]
        }

        override fun with(index: Int, value: Int?): SectionStorage<Int> {
            original.with(index, value)
            return this
        }
    }

    private inner class Values : SectionDataProvider<Int>(null, true) {
        override fun create() = Counted(ArraySectionStorage(arrayOfNulls(ChunkSize.BLOCKS_PER_SECTION)))
    }

    private fun assertBounds(values: Values) {
        val present = (0 until ChunkSize.BLOCKS_PER_SECTION).map { InSectionPosition(it) }.filter { values[it] != null }
        assertEquals(present.size, values.count)
        if (present.isEmpty()) return
        assertEquals(InSectionPosition(present.minOf { it.x }, present.minOf { it.y }, present.minOf { it.z }), values.minPosition)
        assertEquals(InSectionPosition(present.maxOf { it.x }, present.maxOf { it.y }, present.maxOf { it.z }), values.maxPosition)
    }

    @Test
    fun `clearing a full section block by block does not scan it for each`() {
        val values = Values()
        for (index in 0 until ChunkSize.BLOCKS_PER_SECTION) values[InSectionPosition(index)] = 1
        reads = 0
        for (index in 0 until ChunkSize.BLOCKS_PER_SECTION) values[InSectionPosition(index)] = null
        assertTrue(values.isEmpty)
        assertTrue(reads <= ChunkSize.BLOCKS_PER_SECTION * 4, "reads: $reads")
    }

    @Test
    fun `bounds follow removed and added entries`() {
        val random = Random(7)
        val values = Values()
        repeat(400) {
            val position = InSectionPosition(random.nextInt(ChunkSize.BLOCKS_PER_SECTION))
            values[position] = if (random.nextInt(5) < 3) null else 1
            if (it % 3 == 0) assertBounds(values)
        }
        for (index in 0 until ChunkSize.BLOCKS_PER_SECTION) {
            values[InSectionPosition(index)] = null
            if (index % 97 == 0) assertBounds(values)
        }
        assertBounds(values)
    }
}
