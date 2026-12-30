/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.textures

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.textures.TextureUtil.readTexture
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.zip.CRC32
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class TruncatedPngTest {
    private val image = Random(4711).let { random -> BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB).apply { for (y in 0 until SIZE) for (x in 0 until SIZE) setRGB(x, y, random.nextInt()) } }
    private val plain = ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    private val png = plain.copyOf(HEADER) + TEXT + plain.copyOfRange(HEADER, plain.size)

    private fun interlaced(): ByteArray {
        val output = ByteArrayOutputStream()
        val writer = ImageIO.getImageWritersByFormatName("png").next()
        ImageIO.createImageOutputStream(output).use { stream ->
            writer.output = stream
            writer.write(null, IIOImage(image, null, null), writer.defaultWriteParam.apply { progressiveMode = ImageWriteParam.MODE_DEFAULT })
        }
        writer.dispose()
        return output.toByteArray()
    }

    private fun assertPixels(png: ByteArray, message: String) {
        val read = ByteArrayInputStream(png).readTexture()
        assertEquals(Vec2i(SIZE, SIZE), read.size, message)
        for (y in 0 until SIZE) for (x in 0 until SIZE) assertEquals(image.getRGB(x, y), read.getRGBA(x, y).argb, "$message at $x, $y")
    }

    @Test
    fun `chunks that readers skip do not change the pixels`() {
        val end = plain.size - END
        fun insert(at: Int, vararg chunks: ByteArray) = chunks.fold(plain.copyOf(at)) { bytes, chunk -> bytes + chunk } + plain.copyOfRange(at, plain.size)
        assertPixels(plain, "plain")
        assertPixels(insert(HEADER, text(100)), "before the pixels")
        assertPixels(insert(HEADER, chunk("prVt", 0), chunk("prVt", 1), text(70_000)), "several of any size")
        assertPixels(insert(end, text(100)), "after the pixels")
        assertPixels(insert(end, chunk("prVt", 0)), "an empty one after the pixels")
        assertPixels(plain + text(100), "more data after the end")
    }

    @Test
    fun `interlaced images keep their pixels`() {
        val png = interlaced()
        assertEquals(1, png[INTERLACE].toInt())
        assertPixels(png, "interlaced")
        assertPixels(png.copyOf(HEADER) + text(100) + png.copyOfRange(HEADER, png.size), "with another chunk")
    }

    @Test
    fun `a file that ends too early is an error`() {
        for (length in listOf(20, HEADER, HEADER + 8, HEADER + 30, HEADER + TEXT.size - 2, HEADER + TEXT.size, png.size / 2)) {
            val read = CompletableFuture<Unit>()
            Thread { try { ByteArrayInputStream(png, 0, length).readTexture(); read.complete(Unit) } catch (error: Throwable) { read.completeExceptionally(error) } }.apply { isDaemon = true }.start()
            assertIs<IOException>(assertFailsWith<ExecutionException>("$length bytes") { read.get(10, TimeUnit.SECONDS) }.cause)
        }
    }

    private companion object {
        /** The signature and the first chunk */
        const val HEADER = 8 + 25
        const val INTERLACE = 8 + 8 + 12

        /** The last chunk */
        const val END = 12
        const val SIZE = 16

        /** A chunk that readers skip */
        val TEXT = text(100)

        /** A keyword, the separator and the text */
        fun text(length: Int) = "Comment\u0000".encodeToByteArray().let { chunk("tEXt", it + ByteArray(length - it.size) { 'a'.code.toByte() }) }

        /** The case of the letters says that it is private and may be skipped */
        fun chunk(type: String, length: Int) = chunk(type, ByteArray(length) { 'a'.code.toByte() })

        fun chunk(type: String, data: ByteArray): ByteArray {
            val body = type.encodeToByteArray() + data
            return ByteBuffer.allocate(4 + body.size + 4).putInt(data.size).put(body).putInt(CRC32().apply { update(body) }.value.toInt()).array()
        }
    }
}
