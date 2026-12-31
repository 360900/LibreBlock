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

package org.libreblock.gui.rendering.system.base.texture.data.buffer

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.random.Random
import kotlin.test.assertEquals

class RGBA8BufferMipmapTest {
    private val sizes = arrayOf(Vec2i(1, 1), Vec2i(1, 6), Vec2i(6, 1), Vec2i(2, 2), Vec2i(3, 2), Vec2i(2, 3), Vec2i(5, 7), Vec2i(16, 8), Vec2i(9, 16))

    private fun check(buffer: RGBA8Buffer) {
        val mipmap = buffer.mipmap()
        assertEquals(Vec2i(buffer.size.x / 2, buffer.size.y / 2), mipmap.size)
        assertEquals(0, mipmap.data.position())
        assertEquals(mipmap.size.x * mipmap.size.y * 4, mipmap.data.limit())
        for (y in 0 until mipmap.size.y) for (x in 0 until mipmap.size.x) {
            val expected = TexelMean.average(
                buffer.getRGBA(x * 2, y * 2).rgba,
                buffer.getRGBA(x * 2 + 1, y * 2).rgba,
                buffer.getRGBA(x * 2, y * 2 + 1).rgba,
                buffer.getRGBA(x * 2 + 1, y * 2 + 1).rgba,
            )
            assertEquals(expected, mipmap.getRGBA(x, y).rgba, "($x,$y) of ${buffer.size}")
        }
    }

    private fun bytes(size: Vec2i) = Random(size.x * 31 + size.y).nextBytes(size.x * size.y * 4)

    @Test
    fun `channel order`() {
        val mipmap = RGBA8Buffer(Vec2i(2, 2)).apply { fill(10, 20, 30, 40) }.mipmap()
        assertEquals(listOf<Byte>(10, 20, 30, 40), List(4) { mipmap.data.get(it) })
    }

    @Test
    fun `all sizes`() {
        for (size in sizes) {
            val bytes = bytes(size)
            check(RGBA8Buffer(size, bytes))
            check(RGBA8Buffer(size, ByteBuffer.allocateDirect(bytes.size).put(0, bytes)))
            check(RGBA8Buffer(size, ByteBuffer.wrap(bytes).asReadOnlyBuffer()))
        }
    }

    @Test
    fun `byte order and position do not matter and stay`() {
        for (size in sizes) for (order in arrayOf(ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN)) {
            val bytes = bytes(size)
            for (position in intArrayOf(0, 3, bytes.size)) {
                val data = ByteBuffer.wrap(bytes.copyOf()).order(order).position(position)
                check(RGBA8Buffer(size, data))
                assertEquals(order, data.order())
                assertEquals(position, data.position())
                assertEquals(bytes.size, data.limit())
                assertEquals(bytes.toList(), data.array().toList())
            }
        }
    }

    @Test
    fun `part of a larger array`() {
        val size = Vec2i(5, 7)
        val bytes = bytes(size)
        val data = ByteBuffer.wrap(ByteArray(3) + bytes, 3, bytes.size).slice()
        check(RGBA8Buffer(size, data))
        assertEquals(RGBA8Buffer(size, bytes).mipmap().data, RGBA8Buffer(size, data).mipmap().data)
    }
}
