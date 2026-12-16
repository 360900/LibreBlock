/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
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

import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import org.junit.jupiter.api.Test

class NbtDepthTest {

    /** Root compound, [nested] child compounds in a chain, the deepest holding a byte, a string and an int array. */
    private fun chain(nested: Int): ByteArray {
        val out = mutableListOf<Byte>(0x0A)
        repeat(nested) { out += listOf(0x0A, 0x00, 0x00) }
        out += listOf(0x01, 0x00, 0x01, 0x62, 0x05)
        out += listOf(0x08, 0x00, 0x01, 0x73, 0x00, 0x01, 0x78)
        out += listOf(0x0B, 0x00, 0x01, 0x69, 0x00, 0x00, 0x00, 0x00)
        repeat(nested + 1) { out += 0x00 }
        return out.toByteArray()
    }

    @Test
    fun `primitives in the deepest container add no depth`() {
        assertNotNull(InByteBuffer(chain(15)).readNbt(32768, 16, accounted = true))
        assertNotNull(InByteBuffer(chain(511)).readNbt(2097152, 512, accounted = false))
    }

    @Test
    fun `one container past the limit fails`() {
        assertFailsWith<IllegalStateException> { InByteBuffer(chain(16)).readNbt(32768, 16, accounted = true) }
        assertFailsWith<IllegalStateException> { InByteBuffer(chain(512)).readNbt(2097152, 512, accounted = false) }
    }

    @Test
    fun `primitive list elements add no depth`() {
        val list = byteArrayOf(0x09, 0x09, 0x00, 0x00, 0x00, 0x01, 0x01, 0x00, 0x00, 0x00, 0x01, 0x07)
        assertNotNull(InByteBuffer(list).readNbt(32768, 2, accounted = true))
    }
}
