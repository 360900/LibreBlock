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

package org.libreblock.protocol.network

import org.junit.jupiter.api.Test
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.protocol.ProtocolStates
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** ui/multiplayer-realms 2 and protocol/cookies-transfers-links 2: the phase a transfer arrived in decides whether server packs are kept, also once the old connection closed. */
class NetworkConnectionTest {
    private fun connection(vararg states: ProtocolStates?) = NetworkConnection(ServerAddress("test"), false).apply { for (state in states) this.state = state }

    @Test
    fun `no state before connecting`() {
        val connection = connection()
        assertNull(connection.lastState)
        assertFalse(connection.active)
    }

    @Test
    fun `closing during play keeps the play state`() {
        val connection = connection(ProtocolStates.HANDSHAKE, ProtocolStates.LOGIN, ProtocolStates.CONFIGURATION, ProtocolStates.PLAY)
        assertTrue(connection.active)
        connection.state = null
        assertFalse(connection.active)
        assertEquals(ProtocolStates.PLAY, connection.lastState)
    }

    @Test
    fun `closing during configuration or reconfiguration keeps the configuration state`() {
        assertEquals(ProtocolStates.CONFIGURATION, connection(ProtocolStates.LOGIN, ProtocolStates.CONFIGURATION, null).lastState)
        assertEquals(ProtocolStates.CONFIGURATION, connection(ProtocolStates.CONFIGURATION, ProtocolStates.PLAY, ProtocolStates.CONFIGURATION, null).lastState)
    }
}
