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

package org.libreblock.protocol.protocol.buffers

import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["network"])
class VarIntTest {

    private fun encode(value: Int): ByteArray = OutByteBuffer().apply { writeVarInt(value) }.toArray()

    fun `encode test vectors`() {
        assertEquals(encode(778), byteArrayOf(0x8A.toByte(), 0x06))
        assertEquals(encode(256), byteArrayOf(0x80.toByte(), 0x02))
        assertEquals(encode(-1), byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x0F))
    }

    fun `round trip`() {
        for (value in listOf(0, 1, 127, 128, 255, 256, 778, -1, Int.MIN_VALUE, Int.MAX_VALUE)) {
            assertEquals(InByteBuffer(encode(value)).readVarInt(), value)
        }
    }
}
