/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.network.network.client.netty.pipeline.compression

import de.bixilon.kutil.buffer.arbitrary.ArbitraryByteArray
import de.bixilon.kutil.compression.zlib.ZlibUtil.compress
import org.libreblock.protocol.network.network.client.netty.pipeline.compression.exception.SizeMismatchInflaterException
import org.testng.Assert.*
import org.testng.annotations.Test

@Test(groups = ["network"])
class PacketInflaterTest {

    private fun ArbitraryByteArray.decode(): ArbitraryByteArray {
        val inflater = PacketInflater(0xFF)
        return inflater.decode(this)
    }

    private fun hex(value: String): ArbitraryByteArray {
        val bytes = value.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        return ArbitraryByteArray(0, bytes.size, bytes)
    }

    private fun assertBytes(data: ArbitraryByteArray, vararg expected: Int) {
        assertEquals(data.size, expected.size)
        for (index in expected.indices) assertEquals(data.array[data.offset + index].toInt() and 0xFF, expected[index])
    }

    fun `uncompressed packet without data`() {
        val data = ArbitraryByteArray(0, 2, byteArrayOf(0, 1))
        val decoded = data.decode()

        assertSame(decoded.array, data.array)
        assertEquals(decoded.size, 1)
        assertEquals(decoded.offset, 1)
    }

    fun `uncompressed packet with data`() {
        val data = ArbitraryByteArray(0, 4, byteArrayOf(0, 1, 2, 3))
        val decoded = data.decode()

        assertEquals(decoded.size, 3)
        assertEquals(decoded.offset, 1)
    }

    fun `uncompressed packet with offset`() {
        val data = ArbitraryByteArray(2, 2, byteArrayOf(5, 1, 0, 3, 4))
        val decoded = data.decode()

        assertEquals(decoded.size, 1)
        assertEquals(decoded.offset, 3)
    }

    fun `compressed single byte`() {
        val compressed = byteArrayOf(0x01).compress()
        val data = ArbitraryByteArray(0, 1 + compressed.size, byteArrayOf(0x01) + compressed)
        val decoded = data.decode()

        assertNotSame(decoded.array, data.array)
        assertEquals(decoded.size, 1)
        assertEquals(decoded.offset, 0)
    }

    fun `compressed single byte offset`() {
        val compressed = byteArrayOf(0x01).compress()
        val data = ArbitraryByteArray(2, 1 + compressed.size, byteArrayOf(0x7A, 0x7B, 0x01) + compressed + byteArrayOf(0x7C, 0x7D))
        val decoded = data.decode()

        assertNotSame(decoded.array, data.array)
        assertEquals(decoded.size, 1)
        assertEquals(decoded.offset, 0)
    }

    fun `compressed data below threshold`() {
        assertBytes(hex("03 78 01 01 03 00 FC FF 01 02 03 00 0D 00 07").decode(), 1, 2, 3)
    }

    fun `wrong adler trailer`() {
        assertThrows(SizeMismatchInflaterException::class.java) {
            hex("03 78 01 01 03 00 FC FF 01 02 03 00 0D 00 08").decode()
        }
    }

    fun `truncated trailer after enough output`() {
        assertBytes(hex("03 78 01 01 03 00 FC FF 01 02 03").decode(), 1, 2, 3)
    }

    fun `declared length above produced`() {
        assertThrows(SizeMismatchInflaterException::class.java) {
            hex("04 78 01 01 03 00 FC FF 01 02 03").decode()
        }
    }

    fun `declared length below produced`() {
        assertBytes(hex("02 78 01 01 03 00 FC FF 01 02 03").decode(), 1, 2)
    }

    fun `uncompressed frame below threshold`() {
        assertBytes(hex("00 01 02 03").decode(), 1, 2, 3)
    }
}
