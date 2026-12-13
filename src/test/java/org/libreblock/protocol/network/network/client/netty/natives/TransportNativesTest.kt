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

package org.libreblock.protocol.network.network.client.netty.natives

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TransportNativesTest {

    /** Every connection takes the next event loop, whose thread then lives on: rejoining must not keep adding threads. */
    @Test
    fun `connections share a fixed number of event loop threads`() {
        val threads = HashSet<Thread>()
        repeat(10) { NioNatives.pool.next().submit { synchronized(threads) { threads += Thread.currentThread() } }.sync() }
        assertEquals(TransportNatives.LOOPS, threads.size)
    }
}
