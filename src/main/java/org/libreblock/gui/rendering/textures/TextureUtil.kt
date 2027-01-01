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
import de.bixilon.kutil.exception.Broken
import de.bixilon.kutil.file.FileUtil.mkdirParent
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.identified.ResourceLocationUtil.extend
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBAColor.Companion.rgba
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBufferFactory
import org.libreblock.gui.rendering.system.base.texture.skin.SkinImage
import de.matthiasmann.twl.utils.PNGDecoder
import java.awt.color.ColorSpace
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import javax.imageio.ImageIO
import javax.imageio.stream.MemoryCacheImageInputStream

object TextureUtil {
    fun ResourceLocation.texture(): ResourceLocation {
        return this.extend(prefix = "textures/", suffix = ".png")
    }

    /** The sprite id of this texture file. */
    fun ResourceLocation.sprite() = ResourceLocation(namespace, path.removePrefix("textures/").removeSuffix(".png"))

    private fun size(width: Int, height: Int): Vec2i {
        if (width <= 0 || height <= 0) throw IOException("Image has no pixels: ${width}x$height")
        return Vec2i(width, height)
    }

    /** The decoder skips until it has skipped enough, which would never be at the end of a truncated file */
    private class PngStream(bytes: ByteArray) : ByteArrayInputStream(bytes) {
        override fun skip(n: Long): Long {
            val skipped = super.skip(n)
            if (skipped == 0L && n > 0) throw EOFException("The image ends too early")
            return skipped
        }
    }

    private fun InputStream.readTexture1(factory: TextureBufferFactory<*>?): TextureBuffer {
        val decoder = PNGDecoder(this)
        val size = size(decoder.width, decoder.height)
        val buffer = factory?.create(size) ?: when {
            decoder.hasAlphaChannel() && decoder.hasAlpha() -> RGBA8Buffer(size)
            //  else -> RGB8Buffer(size) // TODO: pngdecoder is broken
            else -> RGBA8Buffer(size)
        }
        val format = when {
            buffer.bits == 8 && buffer.components == 4 && buffer.alpha -> PNGDecoder.Format.RGBA
            buffer.bits == 8 && buffer.components == 3 -> PNGDecoder.Format.RGB
            else -> Broken("PNGDecoder can not read to $buffer")
        }
        decoder.decode(buffer.data, decoder.width * buffer.bytes, format)

        return buffer
    }

    private fun InputStream.readTexture2(factory: TextureBufferFactory<*>?): TextureBuffer {
        val image: BufferedImage = ImageIO.read(MemoryCacheImageInputStream(this)) ?: throw IOException("Failed to decode image") // a stream of its own caches on the disk and fails while the client closes
        val size = size(image.width, image.height)
        val buffer = factory?.create(size) ?: RGBA8Buffer(size)

        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                buffer.setRGBA(x, y, image.rgba(x, y))
            }
        }

        return buffer
    }

    internal fun BufferedImage.rgba(x: Int, y: Int): RGBAColor {
        if (colorModel.colorSpace.type != ColorSpace.TYPE_GRAY) return getRGB(x, y).let { (it shl 8) or (it ushr 24) }.rgba()
        // gray is stored linear, getRGB would gamma shift it
        val max = (1 shl sampleModel.getSampleSize(0)) - 1
        val gray = raster.getSample(x, y, 0) * 0xFF / max
        val alpha = if (raster.numBands > 1) raster.getSample(x, y, 1) * 0xFF / max else 0xFF
        return RGBAColor(gray, gray, gray, alpha)
    }

    fun InputStream.readTexture(factory: TextureBufferFactory<*>? = null): TextureBuffer = use {
        val bytes = readBytes()
        try {
            PngStream(bytes).readTexture1(factory)
        } catch (_: Exception) {
            ByteArrayInputStream(bytes).readTexture2(factory)
        }
    }

    /** Like [readTexture], but other image formats fail. */
    fun InputStream.readPng(factory: TextureBufferFactory<*>? = null): TextureBuffer {
        val bytes = use { readBytes() }
        if (!SkinImage.validPng(bytes)) throw IOException("Not a PNG file")
        return ByteArrayInputStream(bytes).readTexture(factory)
    }

    fun dump(file: File, buffer: TextureBuffer, alpha: Boolean, flipY: Boolean) {
        val bufferedImage = BufferedImage(buffer.size.x, buffer.size.y, if (alpha && buffer.alpha) BufferedImage.TYPE_INT_ARGB else BufferedImage.TYPE_INT_RGB)

        for (x in 0 until buffer.size.x) {
            for (y in 0 until buffer.size.y) {
                val rgba = buffer.getRGBA(x, y)

                val targetY = if (flipY) buffer.size.y - (y + 1) else y

                bufferedImage.setRGB(x, targetY, 0xFF shl 24 or rgba.rgb)
                if (alpha) {
                    bufferedImage.alphaRaster.setSample(x, targetY, 0, rgba.alpha)
                }
            }
        }

        file.mkdirParent()

        ImageIO.write(bufferedImage, "png", file)
    }

    fun RGBAColor.isBlack(): Boolean {
        if (alpha == 0x00) return true
        if (rgb == 0x00) return true

        return false
    }
}
