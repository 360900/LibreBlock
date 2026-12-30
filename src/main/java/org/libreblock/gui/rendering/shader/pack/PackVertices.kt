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

package org.libreblock.gui.rendering.shader.pack

/** A growing list of vertices of [stride] bytes as the shaders of resource packs read them */
class PackVertices(val stride: Int, quads: Int = 64) {
    private val ints = stride / Int.SIZE_BYTES
    var data = IntArray(quads * 4 * ints)
        private set
    private var size = 0
    val quads get() = size / (4 * ints)

    fun clear() {
        size = 0
    }

    fun ensure(quads: Int) {
        val needed = size + quads * 4 * ints
        if (needed > data.size) data = data.copyOf(maxOf(needed, data.size * 2))
    }

    fun add(value: Int) {
        data[size++] = value
    }

    fun add(value: Float) = add(value.toRawBits())

    fun add(x: Float, y: Float, z: Float) {
        add(x)
        add(y)
        add(z)
    }

    companion object {
        /** [rgba] from the highest to the lowest byte as `Color` */
        fun color(rgba: Int) = Integer.reverseBytes(rgba)

        private fun byte(value: Float) = (value.coerceIn(-1.0f, 1.0f) * 127.0f).let { if (it < 0.0f) it - 0.5f else it + 0.5f }.toInt() and 0xFF

        /** A unit vector as `Normal` */
        fun normal(x: Float, y: Float, z: Float) = byte(x) or (byte(y) shl 8) or (byte(z) shl 16)
    }
}
