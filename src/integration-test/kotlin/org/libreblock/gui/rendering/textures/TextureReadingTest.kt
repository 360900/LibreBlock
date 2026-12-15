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

package org.libreblock.gui.rendering.textures

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.stream.InputStreamUtil.readAll
import de.bixilon.kutil.unsafe.UnsafeUtil.setUnsafeAccessible
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.textures.TextureUtil.readTexture
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGB8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBufferFactory
import org.testng.Assert.assertEquals
import org.testng.Assert.assertSame
import org.testng.Assert.assertThrows
import org.testng.Assert.expectThrows
import org.testng.annotations.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.nio.channels.ClosedByInterruptException
import java.util.concurrent.CancellationException

@Test(groups = ["texture", "assets"])
class TextureReadingTest {
    private val GRAY_GRAY = TextureReadingTest::class.java.getResourceAsStream("/texture_reading/gray_gray.png")!!.readAll()
    private val GRAY_RGB = TextureReadingTest::class.java.getResourceAsStream("/texture_reading/gray_rgb.png")!!.readAll()
    private val SAND = TextureReadingTest::class.java.getResourceAsStream("/texture_reading/sand.png")!!.readAll()
    private val SAND_INTERLACED = TextureReadingTest::class.java.getResourceAsStream("/texture_reading/sand_interlaced.png")!!.readAll()
    private val SAND_16BIT = TextureReadingTest::class.java.getResourceAsStream("/texture_reading/sand_16bit.png")!!.readAll()

    private val READ_1 = TextureUtil::class.java.getDeclaredMethod("readTexture1", InputStream::class.java, TextureBufferFactory::class.java).apply { setUnsafeAccessible() }
    private val READ_2 = TextureUtil::class.java.getDeclaredMethod("readTexture2", InputStream::class.java, TextureBufferFactory::class.java).apply { setUnsafeAccessible() }

    private fun TextureBuffer.assertGray() {
        assertEquals(size, Vec2i(16, 16))

        assertEquals(getR(0, 0), 0x94)
        assertEquals(getG(0, 0), 0x94)
        assertEquals(getB(0, 0), 0x94)
        assertEquals(getA(0, 0), 0xFF)

        assertEquals(getR(1, 0), 0xC3)
        assertEquals(getR(0, 2), 0xA3)
        assertEquals(getR(0, 4), 0xA2)
    }

    fun `read rgb 1`() {
        val texture = READ_1.invoke(TextureUtil, ByteArrayInputStream(GRAY_RGB), null) as TextureBuffer
        texture.assertGray()
    }

    fun `read rgb 2`() {
        val texture = READ_2.invoke(TextureUtil, ByteArrayInputStream(GRAY_RGB), null) as TextureBuffer
        texture.assertGray()
    }

    @Test(enabled = false)
    fun `read gray 1`() {
        val texture = READ_1.invoke(TextureUtil, ByteArrayInputStream(GRAY_GRAY), null) as TextureBuffer
        texture.assertGray()
    }

    fun `read gray 2`() {
        val texture = READ_2.invoke(TextureUtil, ByteArrayInputStream(GRAY_GRAY), null) as TextureBuffer
        texture.assertGray()
    }

    private fun TextureBuffer.assertSand() {
        assertEquals(getRGBA(0, 0), RGBAColor(0xE7, 0xE4, 0xBB))
        assertEquals(getRGBA(1, 0), RGBAColor(0xDA, 0xCF, 0xA3))
        assertEquals(getRGBA(0, 1), RGBAColor(0xD5, 0xC4, 0x96))
    }

    fun `read1 sand rgba`() {
        val texture = READ_1.invoke(TextureUtil, ByteArrayInputStream(SAND), TextureBufferFactory { RGBA8Buffer(it) }) as TextureBuffer
        texture.assertSand()
    }

    @Test(enabled = false)
    fun `read1 sand rgb`() {
        val texture = READ_1.invoke(TextureUtil, ByteArrayInputStream(SAND), TextureBufferFactory { RGB8Buffer(it) }) as TextureBuffer
        texture.assertSand()
    }

    fun `read2 sand rgba`() {
        val texture = READ_2.invoke(TextureUtil, ByteArrayInputStream(SAND), TextureBufferFactory { RGBA8Buffer(it) }) as TextureBuffer
        texture.assertSand()
    }

    fun `read2 sand rgb`() {
        val texture = READ_2.invoke(TextureUtil, ByteArrayInputStream(SAND), TextureBufferFactory { RGB8Buffer(it) }) as TextureBuffer
        texture.assertSand()
    }

    fun `read interlaced palette`() {
        ByteArrayInputStream(SAND_INTERLACED).readTexture().assertSand()
    }

    fun `read 16 bit`() {
        ByteArrayInputStream(SAND_16BIT).readTexture().assertSand()
    }

    fun `invalid image still fails a required texture read`() {
        assertThrows(IOException::class.java) { "not a png".byteInputStream().readTexture() }
    }

    fun `a cancelled interrupted or fatal decode is not retried`() {
        for (failure in listOf(CancellationException(), InterruptedException(), InterruptedIOException(), ClosedByInterruptException(), AssertionError())) {
            var calls = 0
            val factory = TextureBufferFactory { size ->
                if (++calls == 1) throw failure
                RGBA8Buffer(size)
            }
            assertSame(expectThrows(failure.javaClass) { SAND.inputStream().readTexture(factory) }, failure)
            assertEquals(calls, 1)
        }
    }

    fun `a buffer factory failure is not retried by the fallback decoder`() {
        var calls = 0
        val failure = IllegalArgumentException("factory")
        val factory = TextureBufferFactory { size ->
            calls++
            if (calls == 1) throw failure
            RGBA8Buffer(size)
        }
        assertSame(expectThrows(IllegalArgumentException::class.java) { SAND.inputStream().readTexture(factory) }, failure)
        assertEquals(calls, 1)
    }
}
