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

package org.libreblock.client.server

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.config.profile.profiles.eros.ErosProfile
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.network.session.status.StatusSessionStates
import org.libreblock.protocol.status.ServerStatus
import org.libreblock.protocol.versions.Versions

class ServerListServiceTest {

    @AfterEach
    fun clear() {
        ServerCard.CARDS.clear()
        LANServerListener.clear()
    }

    @Test
    fun `add server`() {
        val profile = ErosProfile()
        val server = ServerListService.add(profile, "Server", "localhost:25565", null, emptyMap(), true)

        assertEquals(listOf(server), profile.server.entries)
        assertEquals("Server", server.name.message)
        assertEquals("localhost:25565", server.address)
        assertTrue(server.queryVersion)
    }

    @Test
    fun `add server with forced version`() {
        val profile = ErosProfile()
        val server = ServerListService.add(profile, "Server", "localhost:25565", Versions.AUTOMATIC, emptyMap(), false)

        assertEquals(Versions.AUTOMATIC, server.forcedVersion)
        assertFalse(server.queryVersion)
    }

    @Test
    fun `edit server`() {
        val profile = ErosProfile()
        val server = ServerListService.add(profile, "Server", "localhost:25565", null, emptyMap(), true)
        val profiles = mapOf(ResourceLocation("libreblock", "test") to "Profile")

        ServerListService.edit(server, null, "Edited", "localhost:25565", Versions.AUTOMATIC, profiles, false)

        assertEquals("Edited", server.name.message)
        assertEquals(Versions.AUTOMATIC, server.forcedVersion)
        assertEquals(profiles, server.profiles)
        assertFalse(server.queryVersion)
    }

    @Test
    fun `edit server address`() {
        val profile = ErosProfile()
        val server = ServerListService.add(profile, "Server", "localhost:25565", null, emptyMap(), true)

        ServerListService.edit(server, null, "Server", "localhost:25566", null, emptyMap(), true)

        assertEquals("localhost:25566", server.address)
    }

    @Test
    fun `remove server`() {
        val profile = ErosProfile()
        val server = ServerListService.add(profile, "Server", "localhost:25565", null, emptyMap(), true)

        ServerListService.remove(profile, server)

        assertTrue(profile.server.entries.isEmpty())
    }

    @Test
    fun `lists custom servers`() {
        val profile = ErosProfile()
        val first = ServerListService.add(profile, "First", "127.0.0.1:25565", null, emptyMap(), true)
        val second = ServerListService.add(profile, "Second", "127.0.0.1:25566", null, emptyMap(), true)
        val model = ServerListModel(profile)

        assertEquals(listOf(first, second), model.visibleCards().map { it.server })
    }

    @Test
    fun `filters full and empty servers`() {
        val profile = ErosProfile()
        val server = ServerListService.add(profile, "Server", "127.0.0.1:25565", null, emptyMap(), true)
        val model = ServerListModel(profile)
        val card = model.card(server)

        card.ping.status = ServerStatus(mapOf("players" to mapOf("online" to 10, "max" to 10)))
        model.filter = ServerFilter(hideFull = true)
        assertTrue(model.visibleCards().isEmpty())

        card.ping.status = ServerStatus(mapOf("players" to mapOf("online" to 0, "max" to 10)))
        model.filter = ServerFilter(hideEmpty = true)
        assertTrue(model.visibleCards().isEmpty())
    }

    @Test
    fun `reads filter defaults from the profile`() {
        val profile = ErosProfile()
        profile.server.list.hideEmpty = true

        assertTrue(ServerListModel(profile).filter.hideEmpty)
    }

    @Test
    fun `lists and clears lan servers`() {
        val model = ServerListModel(ErosProfile())
        model.type = ServerTypes.LAN
        val server = LANServerListener.getServerByBroadcast("10.0.0.1", "[MOTD]LAN[/MOTD][AD]25565[/AD]")
        LANServerType.servers += server

        assertEquals(listOf(server), model.visibleCards().map { it.server })

        LANServerListener.clear()
        assertTrue(model.visibleCards().isEmpty())
    }

    @Test
    fun `lan servers are read only`() {
        val model = ServerListModel(ErosProfile())
        model.type = ServerTypes.LAN

        assertThrows(IllegalStateException::class.java) { model.add("LAN", "127.0.0.1:25565", null, emptyMap(), true) }
    }

    @Test
    fun `model add edit and remove`() {
        val profile = ErosProfile()
        val model = ServerListModel(profile)
        val server = model.add("Server", "127.0.0.1:25565", null, emptyMap(), true)

        model.edit(server, "Edited", "127.0.0.1:25566", Versions.AUTOMATIC, emptyMap(), false)
        assertEquals("Edited", server.name.message)
        assertEquals("127.0.0.1:25566", server.address)
        assertEquals(Versions.AUTOMATIC, server.forcedVersion)

        model.remove(server)
        assertTrue(model.servers.isEmpty())
        assertTrue(ServerCard.CARDS.isEmpty())
    }

    @Test
    fun `renaming a server keeps the current ping`() {
        val profile = ErosProfile()
        val model = ServerListModel(profile)
        val server = model.add("Server", "127.0.0.1:25565", null, emptyMap(), true)
        val card = model.card(server)
        card.ping.state = StatusSessionStates.PING_DONE

        model.edit(server, "Renamed", "127.0.0.1:25565", null, emptyMap(), true)

        assertEquals("Renamed", server.name.message)
        assertEquals(StatusSessionStates.PING_DONE, card.ping.state)
    }

    @Test
    fun `removing a server stops pinging it`() {
        val profile = ErosProfile()
        val model = ServerListModel(profile)
        val server = model.add("Server", "127.0.0.1:25565", null, emptyMap(), true)
        val card = model.card(server)
        card.ping.state = StatusSessionStates.PING_DONE

        model.remove(server)

        assertEquals(StatusSessionStates.WAITING, card.ping.state)
        assertNull(card.ping.connection)
    }
}
