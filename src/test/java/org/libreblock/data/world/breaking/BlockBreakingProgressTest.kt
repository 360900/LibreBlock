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

package org.libreblock.data.world.breaking

import org.junit.jupiter.api.Test
import org.libreblock.data.world.positions.BlockPosition
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Test vectors of spec `rendering/block-breaking-outline`, section "Remote breaker map and local breaking progress". */
class BlockBreakingProgressTest {
    private val a = BlockPosition(5, 64, 5)
    private val b = BlockPosition(6, 64, 5)

    @Test
    fun `local progress stage`() {
        assertEquals(-1, BlockBreakingProgress.stage(0.0f))
        assertEquals(0, BlockBreakingProgress.stage(0.001f))
        assertEquals(5, BlockBreakingProgress.stage(0.5f))
        assertEquals(9, BlockBreakingProgress.stage(0.999f))
    }

    @Test
    fun `maximum stage of all breakers`() {
        val map = BlockBreakingProgress()
        map.update(10, a, 3, 100)
        map.update(20, a, 7, 105)
        assertEquals(7, map[a])

        map.update(20, b, 1, 110)
        assertEquals(3, map[a])
        assertEquals(1, map[b])
    }

    @Test
    fun `removal ignores the position`() {
        val map = BlockBreakingProgress()
        map.update(10, a, 3, 0)
        map.update(10, BlockPosition(0, 0, 0), 10, 0)
        assertNull(map[a])
        assertEquals(emptyMap(), map.stages())
    }

    @Test
    fun `negative and large stages remove`() {
        val map = BlockBreakingProgress()
        map.update(1, a, 9, 0)
        map.update(1, a, -1, 0)
        assertNull(map[a])
        map.update(1, a, 0, 0)
        assertEquals(0, map[a])
        map.update(1, a, 255, 0)
        assertNull(map[a])
    }

    @Test
    fun `one entry per breaker`() {
        val map = BlockBreakingProgress()
        map.update(1, a, 4, 0)
        map.update(1, b, 2, 0)
        assertNull(map[a])
        assertEquals(2, map[b])
    }

    @Test
    fun `equal stages keep both breakers`() {
        val map = BlockBreakingProgress()
        map.update(1, a, 4, 0)
        map.update(2, a, 4, 0)
        map.update(2, a, -1, 0)
        assertEquals(4, map[a])
    }

    private fun expiry(updated: Long, vararg ticks: Pair<Long, Boolean>) {
        val map = BlockBreakingProgress()
        map.update(1, a, 5, updated)
        for ((tick, retained) in ticks) {
            map.tick(tick)
            assertEquals(if (retained) 5 else null, map[a], "tick $tick")
        }
    }

    @Test
    fun `expiry from tick 0`() = expiry(0, 400L to true, 419L to true, 420L to false)

    @Test
    fun `expiry from tick 19`() = expiry(19, 400L to true, 420L to false)

    @Test
    fun `expiry only on multiples of 20`() = expiry(0, 1000L - 1 to true, 1000L to false)

    @Test
    fun clear() {
        val map = BlockBreakingProgress()
        map.update(1, a, 5, 0)
        map.clear()
        assertNull(map[a])
    }
}
