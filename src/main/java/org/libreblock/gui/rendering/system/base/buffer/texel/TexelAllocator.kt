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

package org.libreblock.gui.rendering.system.base.buffer.texel

import java.util.TreeMap
import java.util.TreeSet

/** Best-fit ranges of a texel buffer of [capacity] texels; freed ranges merge with their free neighbours. */
class TexelAllocator(capacity: Int) {
    private val starts = TreeMap<Int, Int>()
    private val sizes = TreeSet<Long>()

    var capacity = 0
        private set
    var used = 0
        private set

    init {
        grow(capacity)
    }

    /** The start of a free range of [size] texels, -1 if none is large enough */
    fun allocate(size: Int): Int {
        require(size > 0) { "Empty range" }
        val fit = sizes.ceiling(key(size, 0)) ?: return -1
        val start = fit.toInt()
        val free = (fit ushr 32).toInt()
        remove(start, free)
        if (free > size) add(start + size, free - size)
        used += size
        return start
    }

    fun free(start: Int, size: Int) {
        require(start >= 0 && size > 0 && start + size <= capacity) { "Range $start+$size outside of $capacity" }
        used -= size
        var from = start
        var to = start + size
        starts.floorEntry(start)?.let { (previous, length) ->
            check(previous + length <= start) { "Range $start+$size is already free" }
            if (previous + length == start) { remove(previous, length); from = previous }
        }
        starts[to]?.let { length -> remove(to, length); to += length }
        add(from, to - from)
    }

    /** Extends the buffer to [capacity] texels */
    fun grow(capacity: Int) {
        require(capacity >= this.capacity) { "Can not shrink" }
        if (capacity == this.capacity) return
        val start = this.capacity
        this.capacity = capacity
        used += capacity - start
        free(start, capacity - start)
    }

    private fun add(start: Int, size: Int) {
        starts[start] = size
        sizes += key(size, start)
    }

    private fun remove(start: Int, size: Int) {
        starts.remove(start)
        sizes -= key(size, start)
    }

    private companion object {
        fun key(size: Int, start: Int) = (size.toLong() shl 32) or start.toLong()
    }
}
