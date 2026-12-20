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
import org.junit.jupiter.api.Test
import org.libreblock.protocol.address.AddressBuilder
import org.libreblock.protocol.address.HandshakeAddress

internal class ServerConnectorTest {

    private fun handshake(typed: String): HandshakeAddress {
        val connection = ServerConnector.connection(typed, false, 778)
        return AddressBuilder.typed(connection.serverAddress, connection.address.reportedHostname, connection.address.port)
    }

    @Test
    fun `an address typed with a scheme connects and hands shake to the same host`() {
        val connection = ServerConnector.connection("https://Example.com:25566/", false, 778)
        assertEquals("Example.com", connection.address.hostname)
        assertEquals(25566, connection.address.port)
        assertEquals("Example.com:25566", connection.serverAddress)
        assertEquals(HandshakeAddress("Example.com", 25566, 2), handshake("https://Example.com:25566/"))
        assertEquals(HandshakeAddress("Example.com", 25566, 2), handshake("http://Example.com:25566"))
    }

    @Test
    fun `an address typed with a scheme and no port does not break the handshake`() {
        val connection = ServerConnector.connection("https://127.0.0.1", false, 778)
        assertEquals("127.0.0.1", connection.serverAddress)
        assertEquals(25565, connection.address.port)
        assertEquals(handshake("127.0.0.1"), handshake("https://127.0.0.1/"))
    }

    @Test
    fun `the connection id survives the cleanup with its case`() {
        assertEquals(HandshakeAddress("example.com?_id=https%3A%2F%2FMyId", 25566, 2), handshake("https://MyId@example.com:25566"))
    }

    @Test
    fun `the typed address keeps its connection id and query`() {
        val typed = "my id@127.0.0.1:25566?x=a/b"
        val connection = ServerConnector.connection(typed, false, 778)
        assertEquals(typed, connection.serverAddress)
        assertEquals("127.0.0.1", connection.address.hostname)
        assertEquals(25566, connection.address.port)
    }

    @Test
    fun `quick play keeps the raw value`() {
        val connection = ServerConnector.connection("Example.com:25566", false, 778, quickPlay = true)
        assertEquals("Example.com:25566", connection.serverAddress)
        assertEquals(HandshakeAddress("Example.com", 25566, 2), handshake("Example.com:25566"))
    }
}
