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

package org.libreblock.data.world.chunk.light.engine

/** 4096 light values of one section: byte-less (one [value] everywhere) or 2048 bytes, cell index 256 y + 16 z + x. */
class LightLayer(
    bytes: ByteArray? = null,
    value: Int = 0,
) {
    var bytes = bytes
        private set
    var value = value
        private set
    private var shared = false

    val byteless get() = bytes == null

    operator fun get(index: Int): Int {
        val bytes = bytes ?: return value
        return (bytes[index shr 1].toInt() shr ((index and 1) shl 2)) and 0x0F
    }

    operator fun set(index: Int, level: Int) {
        if (shared) {
            bytes = bytes?.copyOf()
            shared = false
        }
        val bytes = bytes ?: ByteArray(SIZE) { (value * 0x11).toByte() }.also { this.bytes = it }
        val shift = (index and 1) shl 2
        val byte = index shr 1
        bytes[byte] = ((bytes[byte].toInt() and (0x0F shl shift).inv()) or (level shl shift)).toByte()
    }

    /** Makes a byte-less layer of another value; layers with bytes are left alone. */
    fun fill(value: Int) {
        if (bytes != null) return
        this.value = value
    }

    fun copy() = LightLayer(bytes?.copyOf(), value)

    /** A copy that shares the bytes until this layer is written next; the copy itself must never be written. */
    fun share(): LightLayer {
        if (bytes != null) shared = true
        return LightLayer(bytes, value)
    }

    /** A layer whose 16 rows all repeat the bottom row of this one. */
    fun repeatBottom(): LightLayer {
        val bytes = bytes ?: return LightLayer(null, value)
        return LightLayer(ByteArray(SIZE) { bytes[it and (ROW - 1)] })
    }

    companion object {
        const val SIZE = 2048
        const val ROW = 128

        fun of(array: ByteArray) = if (array.isEmpty()) LightLayer() else LightLayer(array)
    }
}
