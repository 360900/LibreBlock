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

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.config.profile.profiles.eros.ErosProfile
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.versions.Versions

class ServerListServiceTest {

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
}
