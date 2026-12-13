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

package org.libreblock.data.world.container.palette.data.array

import de.bixilon.kutil.memory.allocator.LongAllocator
import org.libreblock.data.world.container.palette.data.PaletteData
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer

class ArrayPaletteData(
    val elementBits: Int,
    override val size: Int,
) : PaletteData {
    private val singleValueMask = (1 shl elementBits) - 1
    private val valuesPerLong = Long.SIZE_BITS / elementBits
    private lateinit var data: LongArray

    override var isEmpty = true

    init {
        check(elementBits in 0..32)
    }

    private fun calculateLongs(): Int {
        return (this.size + valuesPerLong - 1) / valuesPerLong
    }

    private fun checkEmpty(size: Int): Boolean {
        for (i in 0 until size) {
            if (this.data[i] != 0L) {
                return false
            }
        }
        return true
    }

    override fun read(buffer: PlayInByteBuffer) {
        val longs = calculateLongs() // not length prefixed, the size follows from the bits
        this.data = ALLOCATOR.allocate(longs)
        buffer.readLongArray(this.data, longs)
        this.isEmpty = checkEmpty(longs)
    }

    override operator fun get(index: Int): Int {
        val startLong = index / valuesPerLong
        val startOffset = index % valuesPerLong * elementBits
        return (data[startLong] ushr startOffset).toInt() and singleValueMask
    }

    override fun get(target: IntArray) {
        var index = 0
        for (long in 0 until calculateLongs()) {
            var value = data[long]
            for (entry in 0 until valuesPerLong) {
                if (index >= size) return
                target[index++] = value.toInt() and singleValueMask
                value = value ushr elementBits
            }
        }
    }

    override fun free() {
        ALLOCATOR.free(data)
    }

    companion object {
        private val ALLOCATOR = LongAllocator()
    }
}
