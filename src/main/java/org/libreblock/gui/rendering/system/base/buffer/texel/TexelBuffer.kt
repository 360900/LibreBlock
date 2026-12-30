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

import org.libreblock.gui.rendering.system.base.buffer.GpuBuffer

/** A buffer that shaders read texel by texel (usamplerBuffer), each texel four unsigned 32-bit ints (rendering/shaders-core, Packed texel buffer layouts). */
interface TexelBuffer : GpuBuffer {
    val texels: Int

    /** The texel of the bound texture this buffer starts at; buffers of the same [texture] share one, so draws of them need no bind in between */
    val start: Int get() = 0
    val texture: Any get() = this

    /** Replaces the texels from [offset] on of an uploaded buffer by [data], four ints per texel */
    fun update(offset: Int, data: IntArray) = update(offset, data, 0, data.size)

    /** Replaces the texels from [offset] on of an uploaded buffer by the ints [from] until [to] of [data] */
    fun update(offset: Int, data: IntArray, from: Int, to: Int)

    /** The [ints] ints from the texel [offset] of an uploaded buffer on; waits for the GPU */
    fun read(offset: Int, ints: Int): IntArray

    /** Binds the buffer to the texture [unit] */
    fun bind(unit: Int)

    fun drop()

    companion object {
        const val INTS = 4
        const val BYTES = INTS * Int.SIZE_BYTES
    }
}
