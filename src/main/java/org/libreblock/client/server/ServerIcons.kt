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

package org.libreblock.client.server

import java.awt.Image
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import javax.imageio.ImageIO

/** Server favicon checks (spec ui/multiplayer-realms sections 4.4 and 4.6). */
object ServerIcons {
    const val SIZE = 64
    const val MAX_HEADER_SIZE = 1024
    private val MAGIC = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private val BIT_DEPTHS = setOf(1, 2, 4, 8, 16)
    private val COLOR_TYPES = setOf(0, 2, 3, 4, 6)

    fun validHeader(bytes: ByteArray): Boolean {
        if (bytes.size < 26) return false
        for (index in MAGIC.indices) if (bytes[index] != MAGIC[index]) return false
        val buffer = ByteBuffer.wrap(bytes)
        if (buffer.getInt(8) != 13 || buffer.getInt(12) != 0x49484452) return false
        val width = buffer.getInt(16)
        val height = buffer.getInt(20)
        if (bytes[24].toInt() !in BIT_DEPTHS || bytes[25].toInt() !in COLOR_TYPES) return false
        if (width.toLong() * height.toLong() * 8L > Int.MAX_VALUE) return false
        return width <= MAX_HEADER_SIZE && height <= MAX_HEADER_SIZE
    }

    /** Scales an image down to 64 × 64 pixels as PNG, for the fallback icon in the 64 pixel dynamic textures. */
    fun fit(bytes: ByteArray): ByteArray {
        val image = ImageIO.read(ByteArrayInputStream(bytes)) ?: return bytes
        if (image.width <= SIZE && image.height <= SIZE) return bytes
        val scaled = BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB)
        scaled.createGraphics().apply { drawImage(image.getScaledInstance(SIZE, SIZE, Image.SCALE_FAST), 0, 0, null); dispose() }
        return ByteArrayOutputStream().also { ImageIO.write(scaled, "png", it) }.toByteArray()
    }

    /** Whether the whole PNG decodes to exactly 64 × 64 pixels. */
    fun uploadable(bytes: ByteArray): Boolean {
        val image = runCatching { ImageIO.read(ByteArrayInputStream(bytes)) }.getOrNull() ?: return false
        return image.width == SIZE && image.height == SIZE
    }
}
