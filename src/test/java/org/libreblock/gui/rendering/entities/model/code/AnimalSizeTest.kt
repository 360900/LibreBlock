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

package org.libreblock.gui.rendering.entities.model.code

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Random
import java.util.UUID

class AnimalSizeTest {
    private fun check(uuids: List<UUID>) {
        val sizes = uuids.map { AnimalSize.of(it) }
        assertTrue(sizes.all { it in 0.9f..1.1f })
        assertTrue(sizes.min() < 0.91f && sizes.max() > 1.09f)
        assertEquals(1.0, sizes.average(), 0.01)
        assertTrue(sizes.zipWithNext().count { (a, b) -> kotlin.math.abs(a - b) > 0.01f } > sizes.size / 2)
    }

    @Test
    fun `the factors of random ids fill the range evenly`() {
        val random = Random(1L)
        check(List(1000) { UUID(random.nextLong(), random.nextLong()) })
    }

    @Test
    fun `ids that are counted up have different factors too`() {
        check(List(1000) { UUID(0L, it.toLong()) })
        check(List(1000) { UUID(it.toLong(), 0L) })
    }

    @Test
    fun `one id always has the same factor`() {
        val text = "0f8fad5b-d9cb-469f-a165-70867728950e"
        assertEquals(AnimalSize.of(UUID.fromString(text)), AnimalSize.of(UUID.fromString(text)))
        assertEquals(0.9103358f, AnimalSize.of(UUID.fromString(text)), 1.0E-6f) // in every version of the client
    }
}
