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

package org.libreblock.gui.rendering.system.dummy.buffer

import org.libreblock.gui.rendering.system.base.buffer.GpuBufferStates
import org.libreblock.gui.rendering.system.base.buffer.texel.TexelBuffer
import org.libreblock.util.collections.MemoryOptions
import java.nio.IntBuffer

/** Keeps the texels in memory, so tests can read what a shader would. */
class DummyTexelBuffer(val data: IntArray) : TexelBuffer {
    override var state = GpuBufferStates.PREPARING
        private set
    override val texels get() = data.size / TexelBuffer.INTS
    var unit = -1
        private set

    /** The int ranges of every [update] */
    val updates = ArrayList<IntRange>()

    constructor(data: IntBuffer) : this(IntArray(data.limit()).also { data.get(0, it); MemoryOptions.free(data) })

    fun texel(index: Int) = data.copyOfRange(index * TexelBuffer.INTS, (index + 1) * TexelBuffer.INTS)

    override fun init() {
        check(state == GpuBufferStates.PREPARING) { "Already initialized: $state" }
        state = GpuBufferStates.INITIALIZED
    }

    override fun update(offset: Int, data: IntArray, from: Int, to: Int) {
        check(state == GpuBufferStates.INITIALIZED) { "Not uploaded: $state" }
        data.copyInto(this.data, offset * TexelBuffer.INTS, from, to)
        updates += offset * TexelBuffer.INTS until offset * TexelBuffer.INTS + to - from
    }

    override fun read(offset: Int, ints: Int): IntArray {
        check(state == GpuBufferStates.INITIALIZED) { "Not uploaded: $state" }
        return data.copyOfRange(offset * TexelBuffer.INTS, offset * TexelBuffer.INTS + ints)
    }

    override fun bind(unit: Int) {
        check(state == GpuBufferStates.INITIALIZED) { "Not uploaded: $state" }
        this.unit = unit
    }

    override fun unload() {
        check(state == GpuBufferStates.INITIALIZED) { "Not uploaded: $state" }
        state = GpuBufferStates.UNLOADED
    }

    override fun drop() {
        check(state == GpuBufferStates.PREPARING) { "Already initialized: $state" }
        state = GpuBufferStates.UNLOADED
    }
}
