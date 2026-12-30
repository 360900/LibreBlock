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

package org.libreblock.gui.rendering.system.opengl.buffer.texel

import org.libreblock.gui.rendering.system.base.buffer.GpuBufferStates
import org.libreblock.gui.rendering.system.base.buffer.texel.TexelBuffer
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.util.collections.MemoryOptions
import java.nio.IntBuffer

/** Texels placed in the [arena]; if it has no memory for them, they get a buffer texture of their own. */
class OpenGlArenaTexelBuffer(
    private val system: OpenGlRenderSystem,
    private val arena: OpenGlTexelArena,
    private var data: IntBuffer?,
) : TexelBuffer {
    override var state = GpuBufferStates.PREPARING
        private set
    override val texels = data!!.limit() / TexelBuffer.INTS
    override var start = 0
        private set
    var page: OpenGlTexelPage? = null
        private set
    private var own: OpenGlTexelBuffer? = null
    override val texture: Any get() = page ?: own ?: this

    /** The [arena] put this at [start] of [page] */
    fun place(page: OpenGlTexelPage, start: Int) {
        this.page = page
        this.start = start
    }

    override fun init() {
        check(state == GpuBufferStates.PREPARING) { "Already initialized: $state" }
        val data = data!!
        if (arena.place(this)) {
            arena.upload(page!!, start, data.position(0))
            MemoryOptions.free(data)
        } else {
            own = OpenGlTexelBuffer(system, data).apply { init() }
        }
        this.data = null
        state = GpuBufferStates.INITIALIZED
    }

    override fun update(offset: Int, data: IntArray, from: Int, to: Int) {
        check(state == GpuBufferStates.INITIALIZED) { "Not uploaded: $state" }
        own?.let { return it.update(offset, data, from, to) }
        arena.upload(page!!, start + offset, IntBuffer.wrap(data, from, to - from))
    }

    override fun read(offset: Int, ints: Int): IntArray {
        check(state == GpuBufferStates.INITIALIZED) { "Not uploaded: $state" }
        return own?.read(offset, ints) ?: page!!.read(start + offset, ints)
    }

    override fun bind(unit: Int) {
        check(state == GpuBufferStates.INITIALIZED) { "Not uploaded: $state" }
        page?.bind(unit) ?: own!!.bind(unit)
    }

    override fun unload() {
        check(state == GpuBufferStates.INITIALIZED) { "Not uploaded: $state" }
        own?.unload() ?: arena.free(this, page!!, start)
        state = GpuBufferStates.UNLOADED
    }

    override fun drop() {
        check(state == GpuBufferStates.PREPARING) { "Already initialized: $state" }
        data?.let { MemoryOptions.free(it) }
        data = null
        state = GpuBufferStates.UNLOADED
    }
}
