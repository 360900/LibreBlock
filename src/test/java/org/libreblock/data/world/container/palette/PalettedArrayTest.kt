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

package org.libreblock.data.world.container.palette

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import kotlin.random.Random

class PalettedArrayTest {
    private val size = 4096
    private val values = Array(size + 1) { Value(it) }

    private class Value(val id: Int) {
        override fun equals(other: Any?) = other is Value && other.id == id // palette entries are compared by identity, not by equals
        override fun hashCode() = id
        override fun toString() = "v$id"
    }

    private fun assertSameEntries(expected: Array<Value?>, actual: PalettedArray<Value>) {
        for (index in expected.indices) assertSame(expected[index], actual[index], "entry $index")
    }

    @Test
    fun `bits per entry are the smallest power of two for the palette`() {
        for ((entries, bits) in listOf(1 to 0, 2 to 1, 3 to 2, 4 to 2, 5 to 4, 16 to 4, 17 to 8, 256 to 8, 257 to 16, 4096 to 16)) {
            val array = Array<Value?>(size) { values[it % entries] }
            val paletted = PalettedArray.of(array)
            assertEquals(bits, paletted.bits, "$entries entries")
            assertEquals(entries, paletted.paletteSize)
            assertSameEntries(array, paletted)
        }
    }

    @Test
    fun `null is an entry like any other`() {
        val array = arrayOfNulls<Value>(size).also { it[17] = values[3]; it[4095] = values[4] }
        val paletted = PalettedArray.of(array)
        assertEquals(2, paletted.bits)
        assertSameEntries(array, paletted)
        assertNull(PalettedArray.of(arrayOfNulls<Value>(size))[100])
    }

    @Test
    fun `equal but distinct values are distinct entries`() {
        val twin = Value(1)
        val array = Array<Value?>(size) { if (it % 2 == 0) values[1] else twin }
        val paletted = PalettedArray.of(array)
        assertEquals(2, paletted.paletteSize)
        assertSameEntries(array, paletted)
    }

    @Test
    fun `a value of the palette is written in place`() {
        val array = Array<Value?>(size) { values[it % 3] }
        val paletted = PalettedArray.of(array)
        assertSame(paletted, paletted.with(5, values[0]))
        array[5] = values[0]
        assertSameEntries(array, paletted)
        val uniform = PalettedArray.empty<Value>(size)
        assertSame(uniform, uniform.with(7, null))
    }

    @Test
    fun `a new value gives a new array and leaves the old one as it was`() {
        val array = Array<Value?>(size) { values[it % 4] }
        val paletted = PalettedArray.of(array)
        val next = paletted.with(9, values[100])
        assertNotSame(paletted, next)
        assertSameEntries(array, paletted)
        array[9] = values[100]
        assertSameEntries(array, next)
        assertEquals(4, next.bits)
    }

    @Test
    fun `unused palette entries are dropped before the bits grow`() {
        var paletted = PalettedArray.empty<Value>(size)
        val array = arrayOfNulls<Value>(size)
        for (value in 1..300) {
            paletted = paletted.with(0, values[value])
            array[0] = values[value]
        }
        assertEquals(1, paletted.bits)
        assertEquals(2, paletted.paletteSize)
        assertSameEntries(array, paletted)
    }

    @Test
    fun `an entry shared with others stays when one of them is overwritten`() {
        val array = Array<Value?>(size) { if (it < 2) values[1] else values[2] }
        var paletted = PalettedArray.of(array)
        paletted = paletted.with(0, values[3])
        array[0] = values[3]
        assertSameEntries(array, paletted)
        assertEquals(3, paletted.paletteSize)
    }

    @Test
    fun `random writes read back like a plain array`() {
        val random = Random(42)
        for (distinct in listOf(2, 7, 40, 600, size + 1)) {
            val array = Array<Value?>(size) { if (random.nextInt(4) == 0) null else values[random.nextInt(distinct)] }
            var paletted = PalettedArray.of(array)
            repeat(20_000) {
                val index = random.nextInt(size)
                val value = if (random.nextInt(8) == 0) null else values[random.nextInt(distinct)]
                paletted = paletted.with(index, value)
                array[index] = value
            }
            assertSameEntries(array, paletted)
        }
    }

    @Test
    fun `a copy and its source do not see each other's writes`() {
        for (distinct in listOf(1, 3, 40)) {
            val array = Array<Value?>(size) { values[it % distinct] }
            val paletted = PalettedArray.of(array)
            val copy = paletted.copy()
            assertEquals(paletted.bits, copy.bits)
            paletted.with(5, values[0])
            assertSameEntries(array, copy)
            val source = Array(size) { paletted[it] }
            copy.with(6, values[0])
            assertSameEntries(source, paletted)
        }
    }

    @Test
    fun `a small array packed after a large one`() {
        PalettedArray.of(Array<Any?>(4096) { it % 300 })
        val values = Array<Any?>(64) { it % 5 }
        val packed = PalettedArray.of(values)
        assertEquals(values.toList(), List(64) { packed[it] })
    }
}
