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

package org.libreblock.protocol.protocol.encryption

import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import java.security.KeyFactory
import java.security.spec.NamedParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.security.spec.XECPrivateKeySpec

@Test(groups = ["network"])
class LoginKeyExchangeTest {

    private fun hex(value: String) = value.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    fun `zero digest initialisation vectors`() {
        val (serverToClient, clientToServer) = LoginKeyExchange.ivs(ByteArray(32))
        assertEquals(serverToClient, hex("12 D7 4A CA 8E B1 46 5E B7 72 D1 B1 D3 0F 8B 03"))
        assertEquals(clientToServer, hex("AE 3E D8 32 EB EA 66 23 2A 04 DD 1C 06 52 F3 3C"))
        assertEquals(LoginKeyExchange.generatorState(2111290369), 0x5A33B5A6CL)
    }

    fun `negative hash seed sign extends`() {
        val state = LoginKeyExchange.generatorState(-1)
        assertEquals(state, 0xFFFA21131992L)
        val next = LoginKeyExchange.nextGeneratorState(state)
        assertEquals(next, 0x44D96CB30F35L)
        assertEquals(LoginKeyExchange.generatorWord(next), 0x44D96CB3)
    }

    fun `base32 extended hex`() {
        assertEquals(Base32.encode(ByteArray(25)), "0".repeat(40))
        assertEquals(Base32.encode(ByteArray(25) { 0xFF.toByte() }), "V".repeat(40))
        assertEquals(Base32.encode(hex("66 6F 6F 62 61".repeat(5))), "CPNMUOJ1".repeat(5))
    }

    fun `fixed RFC 7748 exchange`() {
        val serverPrivate = hex("77 07 6D 0A 73 18 A5 7D 3C 16 C1 72 51 B2 66 45 DF 4C 2F 87 EB C0 99 2A B1 77 FB A5 1D B9 2C 2A")
        val clientPrivate = hex("5D AB 08 7E 62 4A 8A 4B 79 E1 7F 8B 83 80 0E E6 6F 3B B1 29 26 18 B6 FD 1C 2F 8B 27 FF 88 E0 EB")
        val serverKey = hex("30 2A 30 05 06 03 2B 65 6E 03 21 00 85 20 F0 09 89 30 A7 54 74 8B 7D DC B4 3E F7 5A 0D BF 3A 0D 26 38 1A F4 EB A4 A9 8E AA 9B 4E 6A")
        val clientKey = hex("30 2A 30 05 06 03 2B 65 6E 03 21 00 DE 9E DB 7D 7B 7D C1 B4 D3 5B 61 C2 EC E4 35 37 3F 83 43 C8 5B 78 67 4D AD FC 7E 14 6F 88 2B 4F")
        val factory = KeyFactory.getInstance("XDH")
        val server = factory.generatePublic(X509EncodedKeySpec(serverKey))
        val client = factory.generatePrivate(XECPrivateKeySpec(NamedParameterSpec.X25519, clientPrivate))

        val exchange = LoginKeyExchange.create(client, factory.generatePublic(X509EncodedKeySpec(clientKey)), "Ab", 778, 42, "server", server, true)

        assertEquals(exchange.encryptKey().encoded, hex("32 CC BE 12 59 36 55 9C C5 FF DE 8E A3 0F 95 D9"))
        assertEquals(exchange.decryptKey().encoded, hex("3B 25 B3 85 5B 5F 37 7A 7A A5 F3 1D 91 59 06 C4"))
        assertEquals(exchange.integrityDigest(), hex("FC 4E 45 77 60 6B 98 04 ED 83 5B 68 10 06 4F EA 8F 9D 23 5B FD 35 7B 70 84 F6 29 5A 64 1A 1A E7"))
        assertEquals(exchange.authenticationDigest(), "D6JMTLDOAUG61A43LQCIKSHIQ2RJR3UP5ETNU5M1")
        val (serverToClient, clientToServer) = exchange.ivs()
        assertEquals(serverToClient, hex("36 11 8A 31 54 55 2E A4 EF FF FC 8D 92 C1 6C 92"))
        assertEquals(clientToServer, hex("AC E6 A9 3C 0E B2 B7 A8 85 F0 69 10 0C B4 89 0E"))
    }
}
