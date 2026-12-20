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
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.math.abs

/** Pack icons stretched with nearest sampling to the 64 by 64 icon texture (ui/pack-selection). */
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

    /** Output texel i samples floor((i + 0.5) * size / 64). */
    private fun nearest(output: Int, size: Int) = ((2 * output + 1) * size) / 128

    private fun assertNearest(width: Int, height: Int) {
        val buffer = PackSelectionScreen.fit(png(width, height))!!
        assertEquals(Vec2i(64, 64), buffer.size)
        for (y in 0 until 64) for (x in 0 until 64) {
            assertEquals(Vec2i(nearest(x, width), nearest(y, height)), source(buffer, x, y), "texel $x, $y of $width by $height")
        }
    }

    @Test
    fun `an icon of the texture size is copied texel by texel`() = assertNearest(64, 64)

    @Test
    fun `a small icon is stretched up`() = assertNearest(16, 16)

    @Test
    fun `a large icon samples the texel under each output centre`() {
        assertNearest(128, 128)
        assertNearest(100, 300)
    }

    /** Above a million pixels the decode is subsampled; sides that are whole multiples of 64 still sample exactly. */
    @Test
    fun `an oversized icon decodes subsampled to the same texels`() = assertNearest(2048, 1024)

    @Test
    fun `an oversized icon of any size keeps within half a sampling step`() {
        val width = 2000
        val height = 1100
        val buffer = PackSelectionScreen.fit(png(width, height))!!
        for (y in 0 until 64) for (x in 0 until 64) {
            val sampled = source(buffer, x, y)
            assertTrue(abs(sampled.x - nearest(x, width)) <= width / 64 / 2 + 1, "column $x: ${sampled.x}")
            assertTrue(abs(sampled.y - nearest(y, height)) <= height / 64 / 2 + 1, "row $y: ${sampled.y}")
        }
    }

    @Test
    fun `bytes that are no image give no icon`() {
        assertNull(PackSelectionScreen.fit("not a png".toByteArray()))
    }
}
