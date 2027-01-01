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

package org.libreblock.gui.rendering.gui.gui.screen.menu.options

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test
import org.libreblock.assets.pack.PackSources
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import java.awt.image.BufferedImage
import java.awt.image.IndexColorModel
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import javax.imageio.ImageIO

class PackIconFitTest {

    /** A PNG whose texels hold their own coordinates: x in red and blue, y in green and alpha. */
    private fun png(width: Int, height: Int): ByteArray {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until height) for (x in 0 until width) {
            image.setRGB(x, y, ((255 - (y shr 8)) shl 24) or ((x and 0xFF) shl 16) or ((y and 0xFF) shl 8) or (x shr 8))
        }
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }

    private fun source(buffer: TextureBuffer, x: Int, y: Int) = Vec2i(buffer.getR(x, y) or (buffer.getB(x, y) shl 8), buffer.getG(x, y) or ((255 - buffer.getA(x, y)) shl 8))

    @Test
    fun `pack icons take the nearest texel at every framebuffer pixel centre`() {
        for (size in listOf(Vec2i(16, 16), Vec2i(101, 303), Vec2i(5003, 47), Vec2i(2101, 513))) {
            val bytes = png(size.x, size.y)
            for (side in listOf(32, 64, 96)) {
                val buffer = PackSelectionScreen.decodeIcon(bytes, side)!!
                assertEquals(Vec2i(side), buffer.size)
                for (y in 0 until side) for (x in 0 until side) {
                    val expected = Vec2i((x * 2 + 1) * size.x / (2 * side), (y * 2 + 1) * size.y / (2 * side))
                    assertEquals(expected, source(buffer, x, y), "$size at scale ${side / 32}: $x, $y")
                }
            }
        }
    }

    @Test
    fun `the built-in pack uses the bundled icon`() {
        val pack = PackSources.vanilla { error("The built-in pack's assets are opened separately") }
        assertNotNull(PackSelectionScreen.iconBytes(pack)?.let { PackSelectionScreen.decodeIcon(it, 64) })
    }

    @Test
    fun `bytes that are no image give no icon`() {
        assertNull(PackSelectionScreen.decodeIcon("not a png".toByteArray(), 64))
    }

    @Test
    fun `truncated huge PNG fails without allocating its full image`() {
        val bytes = png(32, 32).copyOf(41)
        ByteBuffer.wrap(bytes).putInt(16, 32_768).putInt(20, 32_768)
        assertNull(PackSelectionScreen.decodeIcon(bytes, 64))
    }

    @Test
    fun `streamed packed palette samples keep their colour and transparency`() {
        val white = 255.toByte()
        val palette = IndexColorModel(2, 2, byteArrayOf(white, 0), byteArrayOf(0, white), byteArrayOf(0, 0), byteArrayOf(0, white))
        val image = BufferedImage(2021, 521, BufferedImage.TYPE_BYTE_BINARY, palette)
        for (y in 0 until image.height) for (x in 0 until image.width) image.raster.setSample(x, y, 0, (x xor y) and 1)
        val bytes = ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
        val icon = PackSelectionScreen.decodeIcon(bytes, 32)!!
        for (y in 0 until 32) for (x in 0 until 32) {
            val column = (2 * x + 1) * image.width / 64
            val row = (2 * y + 1) * image.height / 64
            assertEquals(image.getRGB(column, row), icon.getRGBA(x, y).argb)
        }
    }
}
