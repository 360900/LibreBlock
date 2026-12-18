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

package org.libreblock.protocol.address

import org.libreblock.protocol.packets.c2s.handshake.HandshakeC2SP
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertThrows
import org.testng.annotations.Test

@Test(groups = ["network"])
class AddressBuilderTest {

    private data class TypedCase(val typed: String, val resolvedHost: String, val resolvedPort: Int, val host: String, val port: Int)
    private data class TransferCase(val host: String, val port: Int, val properties: Map<String, String>, val resolvedHost: String, val resolvedPort: Int, val expectedHost: String, val expectedPort: Int)

    fun `typed addresses`() {
        val cases = listOf(
            TypedCase("example.com", "example.com", 25565, "example.com", 25565),
            TypedCase("id@example.com", "example.com", 25565, "example.com?_id=id", 25565),
            TypedCase("a+b%41@example.com", "example.com", 25565, "example.com?_id=a%2Bb%2541", 25565),
            TypedCase("id@example.com?x=1", "example.com", 25565, "example.com?x=1&_id=id", 25565),
            TypedCase("example.com?x=1", "example.com", 25565, "example.com?x=1", 25565),
            TypedCase("example.com?x=a%20b", "example.com", 25565, "example.com?x=a+b", 25565),
            TypedCase("example.com?x=a+b", "example.com", 25565, "example.com?x=a+b", 25565),
            TypedCase("example.com?x=a%2Bb", "example.com", 25565, "example.com?x=a%2Bb", 25565),
            TypedCase("example.com?x=1&x=2", "example.com", 25565, "example.com?x=2", 25565),
            TypedCase("example.com?_id=x", "example.com", 25565, "example.com?_id=x", 25565),
            TypedCase("id@example.com?_id=old", "example.com", 25565, "example.com?_id=id", 25565),
            TypedCase("example.com", "example.com", 25566, "example.com?_o=example.com%3A25565", 25566),
            TypedCase("example.com", "srv.example.net", 25565, "srv.example.net?_o=example.com%3A25565", 25565),
            TypedCase("example.com:25566", "example.com", 25566, "example.com", 25566),
            TypedCase("münchen.example", "xn--mnchen-3ya.example", 25565, "xn--mnchen-3ya.example?_o=m%C3%BCnchen.example%3A25565", 25565),
            TypedCase("1.2.3.4", "1.2.3.4", 25565, "1.2.3.4", 25565),
            TypedCase("[::1]", "0:0:0:0:0:0:0:1", 25565, "0:0:0:0:0:0:0:1?_o=%3A%3A1%3A25565", 25565),
            TypedCase("a".repeat(64), "localhost", 25565, "localhost?_o=${"a".repeat(64)}%3A25565", 25565),
        )
        for (case in cases) {
            val actual = AddressBuilder.typed(case.typed, case.resolvedHost, case.resolvedPort)
            assertEquals(actual.host, case.host, case.typed)
            assertEquals(actual.port, case.port, case.typed)
        }
        assertEquals(AddressBuilder.typed("a".repeat(1024), "a".repeat(1024), 25565).host.length, 1024)
        val tooLong = AddressBuilder.typed("example.com?x=${"a".repeat(1013)}", "example.com", 25565).host
        assertEquals(tooLong.length, 1027)
        assertThrows(Throwable::class.java) { HandshakeC2SP(tooLong, 25565).write(OutByteBuffer()) }
    }

    fun `transfer addresses`() {
        val cases = listOf(
            TransferCase("example.com", 25565, mapOf("_id" to "my id"), "example.com", 25565, "example.com?_id=my+id", 25565),
            TransferCase("example.com", 25565, mapOf("_o" to "old.example:25565"), "example.com", 25565, "example.com", 25565),
            TransferCase("example.com", 25565, mapOf("k" to ""), "example.com", 25565, "example.com?k", 25565),
            TransferCase("example.com", 25565, mapOf("x" to "1"), "srv.example.net", 25566, "srv.example.net?x=1&_o=example.com%3A25565", 25566),
        )
        for (case in cases) {
            val actual = AddressBuilder.transfer(case.host, case.port, case.properties, case.resolvedHost, case.resolvedPort)
            assertEquals(actual.host, case.expectedHost, case.host)
            assertEquals(actual.port, case.expectedPort, case.host)
        }
    }

    fun `transfer targets`() {
        AddressBuilder.validateTransfer("h", 0)
        AddressBuilder.validateTransfer("h", 65535)
        AddressBuilder.validateTransfer("[::1]", 25565)
        AddressBuilder.validateTransfer("::1", 25565)
        AddressBuilder.validateTransfer("h:", 25565)
        AddressBuilder.validateTransfer("[::1]:", 25565)
        for ((host, port) in listOf("h" to -1, "h" to 65536, "h:25565" to 25565, "[::1]:25565" to 25565, "[::1" to 25565, "[::1]x" to 25565, "h:abc" to 25565, "h:99999" to 25565, "h:+1" to 25565, "[h]" to 25565, "[::1]:x" to 25565)) {
            assertThrows(IllegalArgumentException::class.java) { AddressBuilder.validateTransfer(host, port) }
        }
    }

    fun `typed query literal text round trips utf-8`() {
        assertEquals(AddressBuilder.typed("example.com?x=😀", "example.com", 25565).host, "example.com?x=%F0%9F%98%80")
        assertEquals(AddressBuilder.parse("example.com?x=%F0%9F%98%80").properties, listOf("x" to "😀"))
    }

    fun `realms addresses`() {
        assertEquals(AddressBuilder.realms("1.2.3.4:25565", "1.2.3.4", 25565), HandshakeAddress("1.2.3.4", 25565, 2))
        assertEquals(AddressBuilder.realms("1.2.3.4:25565?_id=x&k=v", "1.2.3.4", 25565), HandshakeAddress("1.2.3.4", 25565, 2))
        assertEquals(AddressBuilder.realms("example.com:25565", "example.com", 25565), HandshakeAddress("example.com", 25565, 2))
    }
}
