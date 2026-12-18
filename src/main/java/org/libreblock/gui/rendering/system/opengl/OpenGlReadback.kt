/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.system.opengl

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.gui.rendering.system.base.RenderSystem
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.util.Cleanup
import org.lwjgl.opengl.GL32

internal class OpenGlReadback(
    private val size: Vec2i,
    private var sync: Long,
    private val buffer: Int,
    private val waitSync: (Long) -> Int,
    private val readPixels: (RGBA8Buffer) -> Unit,
    private val deleteSync: (Long) -> Unit,
    private val deleteBuffer: (Int) -> Unit,
) : RenderSystem.Readback {
    private var done = false
    private var released = false

    override val ready: Boolean
        get() {
            if (released) return false
            if (done) return true
            val fence = sync
            if (fence == 0L) {
                done = true
                return true
            }
            val waited = waitSync(fence)
            if (waited == GL32.GL_ALREADY_SIGNALED || waited == GL32.GL_CONDITION_SATISFIED) {
                done = true
                return true
            }
            return false
        }

    override fun take(): TextureBuffer {
        check(!released) { "Readback is cancelled" }
        check(ready) { "Readback is not ready" }
        try {
            val result = RGBA8Buffer(size)
            readPixels(result)
            return result
        } finally {
            release()
        }
    }

    override fun cancel() = release()

    private fun release() {
        if (released) return
        released = true
        val fence = sync
        sync = 0L
        val cleanup = Cleanup()
        cleanup.step { if (fence != 0L) deleteSync(fence) }
        cleanup.step { deleteBuffer(buffer) }
        cleanup.finish()
    }
}
