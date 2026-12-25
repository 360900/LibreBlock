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

package org.libreblock.util.collections.floats

import de.bixilon.kutil.collections.primitive.floats.FloatList
import de.bixilon.kutil.collections.primitive.floats.HeapFloatList
import org.libreblock.util.collections.MemoryOptions
import org.lwjgl.system.MemoryUtil
import java.nio.FloatBuffer

object FloatListUtil {
    const val PREFER_FRAGMENTED = false // realloc is SO fast, the kernel just swaps the page table entries.

    const val DEFAULT_INITIAL_SIZE = 1024

    fun direct(initialSize: Int = DEFAULT_INITIAL_SIZE, fragmented: Boolean = PREFER_FRAGMENTED) = when {
        !MemoryOptions.native -> HeapFloatList(initialSize)
        fragmented -> FragmentedFloatList(initialSize)
        else -> BufferFloatList(initialSize)
    }

    /** Whether both hold the same bits: colours and textures are bits in a float, many of them NaN, which a float comparison takes for equal. */
    fun FloatList.sameBits(other: FloatList): Boolean {
        val size = size
        if (size != other.size) return false
        if (size == 0) return true
        val a = toUnsafeNativeBuffer()
        val b = other.toUnsafeNativeBuffer()
        if (a != null && b != null) return MemoryUtil.memByteBuffer(MemoryUtil.memAddress(a, 0), size * Float.SIZE_BYTES).mismatch(MemoryUtil.memByteBuffer(MemoryUtil.memAddress(b, 0), size * Float.SIZE_BYTES)) < 0
        for (index in 0 until size) if (this[index].toRawBits() != other[index].toRawBits()) return false
        return true
    }

    fun FloatBuffer.copy(sourceOffset: Int, destination: FloatBuffer, destinationOffset: Int, length: Int) {
        if (length == 0) return

        val sourceLimit = this.limit()
        val sourcePosition = this.position()

        val destinationLimit = destination.limit()
        val destinationPositon = destination.position()

        this.limit(sourceOffset + length); this.position(sourceOffset)
        destination.limit(destinationOffset + length); destination.position(destinationOffset)

        destination.put(this)

        this.limit(sourceLimit); this.position(sourcePosition)
        destination.limit(destinationLimit); destination.position(destinationPositon)
    }

    fun FloatArray.copy(sourceOffset: Int, destination: FloatBuffer, destinationOffset: Int, length: Int) {
        if (length == 0) return

        val destinationLimit = destination.limit()
        val destinationPositon = destination.position()

        destination.limit(destinationOffset + length); destination.position(destinationOffset)

        destination.put(this, sourceOffset, length)

        destination.limit(destinationLimit); destination.position(destinationPositon)
    }
}
