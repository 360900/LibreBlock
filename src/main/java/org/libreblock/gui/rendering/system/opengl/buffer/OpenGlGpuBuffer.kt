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

package org.libreblock.gui.rendering.system.opengl.buffer

import org.libreblock.gui.rendering.RenderConstants
import org.libreblock.gui.rendering.RenderingOptions
import org.libreblock.gui.rendering.system.base.buffer.GpuBuffer
import org.libreblock.gui.rendering.system.base.buffer.GpuBufferStates
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.error.MemoryLeakException
import org.libreblock.util.Cleanup
import org.lwjgl.opengl.GL15.*
import java.lang.ref.Cleaner
import java.util.concurrent.atomic.AtomicInteger

abstract class OpenGlGpuBuffer(
    protected var system: OpenGlRenderSystem,
) : GpuBuffer {
    private val leak = if (RenderingOptions.debugGpuMemoryLeaks) LeakCheck(system, Exception()).also { CLEANER.register(this, it) } else null
    final override var state: GpuBufferStates = GpuBufferStates.PREPARING
        private set(value) {
            field = value
            leak?.initialized = value == GpuBufferStates.INITIALIZED
        }

    protected var id: Int = -1
        private set

    protected abstract val glType: Int

    override fun init() {
        if (this.state != GpuBufferStates.PREPARING) throw IllegalStateException("Already initialized (buffer=$this, state=$state)")
        system.log { "Init gpu buffer $this" }
        id = system.bufferNames.next()

        unsafeBind()
        initialUpload()
        unsafeUnbind()

        state = GpuBufferStates.INITIALIZED
        LIVE.incrementAndGet()
    }

    protected abstract fun initialUpload()
    protected abstract fun unsafeDrop()

    protected fun unsafeBind() {
        if (system.boundBuffer[glType] == id) {
            return
        }
        gl { glBindBuffer(glType, id) }
        system.boundBuffer.put(glType, id) // operator fun allocates an int
    }


    open fun bind() {
        assert(state == GpuBufferStates.INITIALIZED)
        unsafeBind()
    }

    protected fun unsafeUnbind() {
        if (RenderConstants.DIRTY_BUFFER_UNBIND) {
            // This is unclean, yes. But it is not required to do at all (we always bind another buffer), so this saves a ton of gl calls
            return
        }
        gl { glBindBuffer(glType, -1) }
        system.boundBuffer -= glType
    }

    open fun unbind() {
        if (this.state != GpuBufferStates.INITIALIZED) throw IllegalStateException("Not uploaded (buffer=$this, state=$state)")
        unsafeUnbind()
    }

    override fun unload() {
        if (this.state != GpuBufferStates.INITIALIZED) throw IllegalStateException("Not uploaded (buffer=$this, state=$state)")
        release()
    }

    /** Frees whatever exists, also after a failed upload. */
    fun drop() {
        if (state != GpuBufferStates.UNLOADED) release()
    }

    /** Runs every step once, even if one throws. */
    protected open fun release() {
        val id = id
        if (state == GpuBufferStates.INITIALIZED) LIVE.decrementAndGet()
        this.id = -1
        state = GpuBufferStates.UNLOADED
        val cleanup = Cleanup()
        if (id >= 0) cleanup.step {
            if (system.boundBuffer[glType] == id) system.boundBuffer -= glType
            gl { glDeleteBuffers(id) }
        }
        cleanup.step { unsafeDrop() }
        cleanup.finish()
    }

    private class LeakCheck(val system: OpenGlRenderSystem, val creation: Exception) : Runnable {
        @Volatile var initialized = false

        override fun run() {
            if (initialized && system.active) MemoryLeakException("Buffer has not been unloaded!", cause = creation).printStackTrace()
        }
    }

    companion object {
        val LIVE = AtomicInteger()
        private val CLEANER: Cleaner by lazy { Cleaner.create() }
    }
}
