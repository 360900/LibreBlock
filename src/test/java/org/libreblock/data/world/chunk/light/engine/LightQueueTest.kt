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

package org.libreblock.data.world.chunk.light.engine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Wave queues, spec `light/engine` 2.2.2 and 2.2.3. */
class LightQueueTest {

    @Test
    fun `first in first out across growth`() {
        val queue = LightQueue()
        repeat(100) { queue.add(it.toLong(), it) }
        repeat(50) { assertEquals(queue.position, it.toLong()); queue.poll() }
        repeat(1000) { queue.add(100L + it, 100 + it) }
        for (expected in 50 until 1100) {
            assertEquals(queue.position, expected.toLong())
            assertEquals(queue.entry, expected)
            queue.poll()
        }
        assertTrue(queue.empty)
    }

    @Test
    fun `entry bits`() {
        val entry = LightQueue.entry(12, LightQueue.except(4), emission = true)
        assertEquals(LightQueue.level(entry), 12)
        assertEquals(LightQueue.directions(entry), 0x2F)
        assertTrue(LightQueue.emission(entry))
        assertFalse(LightQueue.shapeless(entry))
    }
}
