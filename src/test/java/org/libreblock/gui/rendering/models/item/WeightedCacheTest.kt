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

package org.libreblock.gui.rendering.models.item

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class WeightedCacheTest {
    private val cache = WeightedCache<String, IntArray>(3, 100) { it.size }

    @Test
    fun `the entry used longest ago goes first`() {
        for (key in listOf("a", "b", "c")) cache[key] = IntArray(1)
        cache["a"]
        cache["d"] = IntArray(1)
        assertNull(cache["b"])
        assertNotNull(cache["a"])
        assertEquals(3, cache.size)
    }

    @Test
    fun `large entries take the room of several`() {
        cache["a"] = IntArray(40)
        cache["b"] = IntArray(40)
        cache["c"] = IntArray(40)
        assertNull(cache["a"])
        assertEquals(80L, cache.total)
        cache["d"] = IntArray(1000)
        assertNotNull(cache["d"])
        assertEquals(1, cache.size)
        cache["e"] = IntArray(1)
        assertNull(cache["d"])
        assertEquals(1L, cache.total)
    }

    @Test
    fun `a replaced entry counts once`() {
        repeat(5) { cache["a"] = IntArray(60) }
        assertEquals(60L, cache.total)
    }
}
