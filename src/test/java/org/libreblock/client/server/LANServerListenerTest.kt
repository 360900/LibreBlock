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
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LANServerListenerTest {

    @Test
    fun `parse broadcast`() {
        val server = LANServerListener.getServerByBroadcast("192.168.0.2", "[MOTD]Test world[/MOTD][AD]25565[/AD]")

        assertEquals("192.168.0.2:25565", server.address)
        assertTrue(server.name.message.contains("Test world"))
    }

    @Test
    fun `parse broadcast with address`() {
        val server = LANServerListener.getServerByBroadcast("192.168.0.2", "[MOTD]Test[/MOTD][AD]192.168.0.2:25565[/AD]")

        assertEquals("192.168.0.2:25565", server.address)
    }

    @Test
    fun `reject invalid broadcast`() {
        assertThrows(IllegalArgumentException::class.java) {
            LANServerListener.getServerByBroadcast("192.168.0.2", "invalid")
        }
    }

    @Test
    fun `reject invalid port`() {
        assertThrows(IllegalStateException::class.java) {
            LANServerListener.getServerByBroadcast("192.168.0.2", "[MOTD]Test[/MOTD][AD]80[/AD]")
        }
    }
}
