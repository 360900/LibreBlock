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

package org.libreblock.singleplayer

import org.junit.jupiter.api.Test
import java.net.ServerSocket
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class PortAllocatorTest {
    @Test
    fun `allocate pair returns two distinct free loopback ports`() {
        val pair = PortAllocator.allocatePair()

        assertNotEquals(pair.server, pair.management)
        assertTrue(PortAllocator.isFree(pair.server))
        assertTrue(PortAllocator.isFree(pair.management))
    }

    @Test
    fun `preferred port is reused when free`() {
        val port = ServerSocket(0, 1, PortAllocator.LOOPBACK).use { it.localPort }

        assertEquals(port, PortAllocator.allocate(preferred = port))
    }

    @Test
    fun `occupied preferred port is retried`() {
        ServerSocket(0, 1, PortAllocator.LOOPBACK).use { socket ->
            val port = socket.localPort
            assertFalse(PortAllocator.isFree(port))

            val allocated = PortAllocator.allocate(preferred = port)

            assertNotEquals(port, allocated)
            assertTrue(PortAllocator.isFree(allocated))
        }
    }

    @Test
    fun `excluded ports are not returned`() {
        val excluded = PortAllocator.allocatePair()
        val pair = PortAllocator.allocatePair(excluded = setOf(excluded.server, excluded.management))

        assertNotEquals(excluded.server, pair.server)
        assertNotEquals(excluded.management, pair.server)
        assertNotEquals(excluded.server, pair.management)
        assertNotEquals(excluded.management, pair.management)
    }

    @Test
    fun `pair never returns the same port twice`() {
        val pair = PortAllocator.allocatePair(preferred = Pair(25565, 25565))

        assertNotEquals(pair.server, pair.management)
    }
}
