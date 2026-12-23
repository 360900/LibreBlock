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

package org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.libreblock.client.server.ServerData
import org.libreblock.client.server.LegacyPing
import org.libreblock.client.server.ServerPingState
import org.libreblock.client.server.ServerPinger
import org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer.ServerListSprites.IconActions

class ServerListSpritesTest {

    @Test
    fun `latency bars`() {
        val expected = mapOf(149L to 5, 150L to 4, 299L to 4, 300L to 3, 599L to 3, 600L to 2, 999L to 2, 1000L to 1, 0L to 5, -20L to 5)
        for ((ping, bars) in expected) assertEquals("server_list/ping_$bars", ServerListSprites.latency(ping), "ping $ping")
    }

    @Test
    fun `pinging animation`() {
        assertEquals("server_list/pinging_1", ServerListSprites.pinging(0, 0))
        assertEquals("server_list/pinging_5", ServerListSprites.pinging(400, 0))
        assertEquals("server_list/pinging_4", ServerListSprites.pinging(500, 0))
        assertEquals("server_list/pinging_1", ServerListSprites.pinging(250, 3))
    }

    @Test
    fun `status icon and tooltip by state`() {
        val server = ServerData("A", "a")
        assertEquals("server_list/ping_1", ServerListSprites.status(server, 0, 0))
        assertEquals("multiplayer.status.pinging", ServerListSprites.tooltip(server).first)
        server.state = ServerPingState.UNREACHABLE
        assertEquals("server_list/unreachable", ServerListSprites.status(server, 0, 0))
        assertEquals("multiplayer.status.no_connection", ServerListSprites.tooltip(server).first)
        server.state = ServerPingState.INCOMPATIBLE
        assertEquals("server_list/incompatible", ServerListSprites.status(server, 0, 0))
        assertEquals("multiplayer.status.incompatible", ServerListSprites.tooltip(server).first)
        server.state = ServerPingState.SUCCESSFUL
        server.ping = 320
        assertEquals("server_list/ping_3", ServerListSprites.status(server, 0, 0))
        assertEquals(Pair("multiplayer.status.ping", 320L), ServerListSprites.tooltip(server))
    }

    @Test
    fun `an old protocol answer keeps the last pinging sprite`() {
        val server = ServerData("A", "a")
        server.state = ServerPingState.PINGING
        assertEquals("server_list/pinging_5", ServerListSprites.status(server, 400, 0))
        ServerPinger.applyLegacy(server, LegacyPing.Status("1.6.4", "Hello", 3, 20))
        assertEquals(ServerPingState.INCOMPATIBLE, server.state)
        assertEquals("server_list/pinging_5", ServerListSprites.status(server, 0, 0))
        assertEquals("multiplayer.status.pinging", ServerListSprites.tooltip(server).first)
        server.resetPing()
        assertEquals("server_list/ping_1", ServerListSprites.status(server, 400, 0))
    }

    @Test
    fun `the pinging animation runs on while no ping has answered`() {
        val server = ServerData("A", "a")
        server.state = ServerPingState.PINGING
        server.motd = ServerPinger.cannotConnect()
        assertEquals("server_list/pinging_1", ServerListSprites.status(server, 0, 0))
        assertEquals("server_list/pinging_3", ServerListSprites.status(server, 1_000_200, 0))
    }

    @Test
    fun `lan scanning dots`() {
        assertEquals(listOf("O o o", "O o o", "o O o", "o o O", "o O o", "O o o"), listOf(0L, 299L, 300L, 600L, 900L, 1200L).map(ServerListSprites::dots))
    }

    @Test
    fun `favicon overlay regions`() {
        assertEquals(IconActions.JOIN, ServerListSprites.iconAction(16, 0, 0, 1))
        assertEquals(IconActions.MOVE_UP, ServerListSprites.iconAction(15, 15, 1, 2))
        assertEquals(IconActions.MOVE_DOWN, ServerListSprites.iconAction(15, 16, 0, 2))
        assertNull(ServerListSprites.iconAction(15, 15, 0, 2))
        assertNull(ServerListSprites.iconAction(15, 16, 1, 2))
        assertNull(ServerListSprites.iconAction(32, 0, 0, 2))
    }
}
