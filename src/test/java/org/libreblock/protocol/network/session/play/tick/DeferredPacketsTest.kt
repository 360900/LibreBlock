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


package org.libreblock.protocol.network.session.play.tick

import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.system.window.EventPolling
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.common.HeartbeatC2SP
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DeferredPacketsTest {
    private var start = -1L
    private val sent = mutableListOf<C2SPacket>()
    private val deferred = DeferredPackets({ EventPolling.stalled(start, it) }) { sent += it }

    private fun ids() = sent.map { (it as HeartbeatC2SP).id }

    @Test
    fun `stall needs more than 200 ms of polling`() {
        assertFalse(EventPolling.stalled(-1L, 10000L))
        assertFalse(EventPolling.stalled(9800L, 10000L))
        assertTrue(EventPolling.stalled(9799L, 10000L))
    }

    @Test
    fun `not stalled sends immediately`() {
        start = 9800L
        deferred.send(HeartbeatC2SP(42L), 10000L)
        assertEquals(listOf(42L), ids())
        assertEquals(0, deferred.size)
    }

    private fun defer() {
        start = 9799L
        deferred.send(HeartbeatC2SP(42L), 10000L)
        assertEquals(emptyList(), ids())
        assertEquals(1, deferred.size)
    }

    @Test
    fun `stalled keep alive stays queued until it expires`() {
        defer()
        deferred.tick(69999L)
        assertEquals(1, deferred.size)
        assertEquals(emptyList(), ids())
        deferred.tick(70000L)
        assertEquals(0, deferred.size)
        assertEquals(emptyList(), ids())
    }

    @Test
    fun `cleared stall sends even at expiry`() {
        defer()
        start = -1L
        deferred.tick(70000L)
        assertEquals(listOf(42L), ids())
        assertEquals(0, deferred.size)
    }

    @Test
    fun `flushes in insertion order`() {
        start = 0L
        deferred.send(HeartbeatC2SP(1L), 1000L)
        deferred.send(HeartbeatC2SP(2L), 2000L)
        start = -1L
        deferred.tick(3000L)
        assertEquals(listOf(1L, 2L), ids())
    }

    @Test
    fun `a new session phase loses the stored answers`() {
        defer()
        deferred.clear()
        start = -1L
        deferred.tick(10001L)
        assertEquals(emptyList(), ids())
    }
}
