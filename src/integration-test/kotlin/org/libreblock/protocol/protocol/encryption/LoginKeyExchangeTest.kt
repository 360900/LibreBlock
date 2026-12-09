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
}
