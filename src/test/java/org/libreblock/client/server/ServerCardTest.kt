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
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.libreblock.config.profile.profiles.eros.ErosProfile
import org.libreblock.config.profile.profiles.eros.server.entries.ErosServer
import org.libreblock.config.profile.profiles.eros.server.entries.LANServer
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.protocol.versions.Versions

class ServerCardTest {

    @AfterEach
    fun clearCards() {
        ServerCard.CARDS.clear()
    }

    @Test
    fun `requires an account`() {
        val card = ServerCard(LANServer("localhost:25565"))

        assertEquals(ConnectError.NO_ACCOUNT, card.canConnect(null))
    }

    @Test
    fun `requires a known version`() {
        val card = ServerCard(LANServer("localhost:25565"))

        assertEquals(ConnectError.UNKNOWN_VERSION, card.canConnect(OfflineAccount("Test", null)))
    }

    @Test
    fun `forced version allows connecting`() {
        val server = ErosServer(profile = ErosProfile(), address = "localhost:25565", forcedVersion = Versions.AUTOMATIC)
        val card = ServerCard(server)

        assertNull(card.canConnect(OfflineAccount("Test", null)))
    }
}
