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

package org.libreblock.gui.rendering.system.base.texture.skin

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import java.nio.ByteBuffer

/** Legacy 64x32 expansion and alpha normalization of downloaded body skins. */
object SkinImage {
    // sx, sy, dx, dy, w, h
    private val LEGACY_COPIES = arrayOf(
        intArrayOf(4, 16, 20, 48, 4, 4),
        intArrayOf(8, 16, 24, 48, 4, 4),
        intArrayOf(0, 20, 24, 52, 4, 12),
        intArrayOf(4, 20, 20, 52, 4, 12),
        intArrayOf(8, 20, 16, 52, 4, 12),
        intArrayOf(12, 20, 28, 52, 4, 12),
        intArrayOf(44, 16, 36, 48, 4, 4),
        intArrayOf(48, 16, 40, 48, 4, 4),
        intArrayOf(40, 20, 40, 52, 4, 12),
        intArrayOf(44, 20, 36, 52, 4, 12),
        intArrayOf(48, 20, 32, 52, 4, 12),
        intArrayOf(52, 20, 44, 52, 4, 12),
    )
    private const val HAT_THRESHOLD = 128
    private val SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private const val CHUNK_FRAME = 12L // length, type and checksum
    private const val IEND = 0x49454E44
    private val BIT_DEPTHS = setOf(1, 2, 4, 8, 16)
    private val COLOR_TYPES = setOf(0, 2, 3, 4, 6)

    /** The PNG header checks of a downloaded texture: signature, a 13 byte IHDR, a known bit depth and colour type, and 16 bit pixels whose byte count fits an int. */
    fun validPng(bytes: ByteArray): Boolean {
        if (bytes.size < 33) return false
        for (index in SIGNATURE.indices) if (bytes[index] != SIGNATURE[index]) return false
        val buffer = ByteBuffer.wrap(bytes)
        if (buffer.getInt(8) != 13 || buffer.getInt(12) != 0x49484452) return false
        val depth = bytes[24].toInt()
        if (depth !in BIT_DEPTHS || bytes[25].toInt() !in COLOR_TYPES) return false
        return depth != 16 || 4L * buffer.getInt(16) * buffer.getInt(20) * 2L <= Int.MAX_VALUE
    }

    /** Whether [bytes] is a PNG with every chunk up to the closing one: a download that was cut off lacks it. */
    fun completePng(bytes: ByteArray): Boolean {
        if (!validPng(bytes)) return false
        val buffer = ByteBuffer.wrap(bytes)
        var offset = SIGNATURE.size.toLong()
        while (offset + CHUNK_FRAME <= bytes.size) {
            val length = buffer.getInt(offset.toInt())
            if (length < 0) return false
            val type = buffer.getInt(offset.toInt() + 4)
            offset += CHUNK_FRAME + length
            if (type == IEND) return offset <= bytes.size
        }
        return false
    }

    fun process(image: TextureBuffer): TextureBuffer {
        val height = image.size.y
        if (image.size.x != 64 || (height != 32 && height != 64)) throw IllegalSkinError("Invalid skin size: ${image.size}")
        val legacy = height == 32
        val skin = RGBA8Buffer(Vec2i(64, 64))
        for (y in 0 until height) {
            for (x in 0 until 64) {
                skin.setRGBA(x, y, image.getR(x, y), image.getG(x, y), image.getB(x, y), image.getA(x, y))
            }
        }
        if (legacy) {
            for (copy in LEGACY_COPIES) {
                val (sx, sy, dx, dy, w) = copy
                for (j in 0 until copy[5]) {
                    for (i in 0 until w) {
                        skin.setRGBA(dx + w - 1 - i, dy + j, skin.getRGBA(sx + i, sy + j))
                    }
                }
            }
        }
        skin.opaque(0, 0, 32, 16)
        if (legacy) skin.stripHat()
        skin.opaque(0, 16, 64, 32)
        skin.opaque(16, 48, 48, 64)
        return skin
    }

    private fun TextureBuffer.opaque(x0: Int, y0: Int, x1: Int, y1: Int) {
        for (y in y0 until y1) {
            for (x in x0 until x1) {
                setRGBA(x, y, getR(x, y), getG(x, y), getB(x, y), 0xFF)
            }
        }
    }

    private fun TextureBuffer.stripHat() {
        for (y in 0 until 32) {
            for (x in 32 until 64) {
                if (getA(x, y) < HAT_THRESHOLD) return
            }
        }
        for (y in 0 until 32) {
            for (x in 32 until 64) {
                setRGBA(x, y, getR(x, y), getG(x, y), getB(x, y), 0x00)
            }
        }
    }
}
