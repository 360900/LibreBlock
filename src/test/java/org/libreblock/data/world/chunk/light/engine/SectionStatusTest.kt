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

package org.libreblock.data.world.chunk.light.engine

import org.junit.jupiter.api.Test
import java.util.Random
import kotlin.test.assertEquals

class SectionStatusTest {
    private val status = SectionStatus()
    private val flags = HashSet<Triple<Int, Int, Int>>()

    private fun cube(section: Triple<Int, Int, Int>): List<Triple<Int, Int, Int>> {
        val cube = ArrayList<Triple<Int, Int, Int>>()
        for (dx in -1..1) for (dy in -1..1) for (dz in -1..1) cube += Triple(section.first + dx, section.second + dy, section.third + dz)
        return cube
    }

    private fun covered(section: Triple<Int, Int, Int>) = cube(section).any { it in flags }

    /** The section itself, then its neighbours with x outermost, then y, then z. */
    private fun order(section: Triple<Int, Int, Int>) = listOf(section) + cube(section).filter { it != section }

    /** Around the ends of the machine words and of the highest world. */
    @Test
    fun `each change reports the sections that start or stop having a non-empty neighbour, in order`() {
        val random = Random(3)
        for (base in intArrayOf(-128, -98, -34, -3, 30, 94, 124)) repeat(600) { step ->
            val section = Triple(random.nextInt(4) - 2, base + random.nextInt(5), random.nextInt(4) + 1_000_000)
            val value = random.nextInt(step / 150 + 2) == 0
            val before = order(section).associateWith(::covered)
            if (value) flags += section else flags -= section
            val expected = order(section).filter { covered(it) != before[it] }

            val changed = ArrayList<Triple<Int, Int, Int>>()
            status.select(section.first, section.third)
            if (status.selected(section.second) != value) status.set(section.second, value) { x, y, z -> changed += Triple(x, y, z) }
            assertEquals(expected, changed)
            assertEquals(value, status[section.first, section.second, section.third])
            assertEquals(cube(section).count { it != section && it in flags }, status.count(section.first, section.second, section.third))
        }
    }

    @Test
    fun `an emptied column reports what its sections report one by one`() {
        val random = Random(4)
        repeat(300) {
            repeat(12) {
                val section = Triple(random.nextInt(5), random.nextInt(256) - 128, random.nextInt(5))
                if (flags.add(section)) { status.select(section.first, section.third); status.set(section.second, true) { _, _, _ -> } }
            }
            val x = random.nextInt(5)
            val z = random.nextInt(5)
            val column = flags.filter { it.first == x && it.third == z }
            val before = column.flatMapTo(HashSet(), ::cube)
            flags -= column.toSet()
            val changed = ArrayList<Triple<Int, Int, Int>>()
            status.clear(x, z) { cx, cy, cz -> changed += Triple(cx, cy, cz) }
            assertEquals(changed.size, changed.toSet().size)
            assertEquals(before.filterTo(HashSet()) { !covered(it) }, changed.toSet())
        }
    }
}
