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

package org.libreblock.gui.rendering.system.base.texture.array

import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Texture pixels are read on other threads before their upload, within a memory limit. */
class ReadAheadTest {
    private val started = ConcurrentLinkedQueue<Int>()

    private fun ahead(maxBytes: Long, sizes: List<Long>) = ReadAhead(sizes, maxBytes) { started += it; it }

    @Test
    fun `the results come in order and never hold more than the limit`() {
        val sizes = List(50) { 1L + it % 7 }
        val ahead = ahead(20, sizes)
        for (index in sizes.indices) {
            assertTrue(ahead.held in 1..20, "${ahead.held} held")
            assertEquals(index, ahead.take())
            assertTrue(ahead.held in sizes[index]..20, "${ahead.held} held")
        }
        assertEquals(sizes.indices.toList(), started.sorted())
    }

    @Test
    fun `results larger than the limit are held one at a time`() {
        val ahead = ahead(48, List(8) { 85L })
        for (index in 0 until 8) {
            assertEquals(85, ahead.held)
            assertEquals(index, ahead.take())
            assertEquals(85, ahead.held)
            assertEquals(index + 1, started.size, "the next one waits until this one is uploaded")
        }
    }

    @Test
    fun `waiting reads the next result, whose failure is left to taking it`() {
        val go = CountDownLatch(1)
        val ahead = ReadAhead(List(3) { 10L }, 10) { if (it == 1) go.await(10, TimeUnit.SECONDS); check(it < 2); it }
        ahead.await()
        assertTrue(ahead.ready)
        assertEquals(0, ahead.take())
        assertFalse(ahead.ready)
        assertEquals(10, ahead.held)
        go.countDown()
        ahead.await()
        assertTrue(ahead.ready)
        assertEquals(1, ahead.take())
        ahead.await()
        assertFailsWith<Exception> { ahead.take() }
        assertTrue(ahead.ready, "nothing is left to wait for")
    }

    @Test
    fun `small results are read before they are taken`() {
        val read = CountDownLatch(4)
        val ahead = ReadAhead(List(6) { 10L }, 40) { read.countDown(); it }
        assertTrue(read.await(10, TimeUnit.SECONDS))
        assertEquals(40, ahead.held)
        assertEquals(0, ahead.take())
        assertEquals(40, ahead.held)
        assertEquals(List(5) { it + 1 }, List(5) { ahead.take() })
        assertEquals(10, ahead.held)
    }
}
