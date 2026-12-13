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

package org.libreblock.gui.rendering.system.base.texture.array.font

import de.bixilon.kutil.concurrent.lock.Lock
import de.bixilon.kutil.concurrent.pool.ThreadPool.Priorities.HIGH
import de.bixilon.kutil.concurrent.pool.io.DefaultIOPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.base.texture.array.TextureArray
import org.libreblock.gui.rendering.system.base.texture.array.TextureArrayStates
import org.libreblock.gui.rendering.system.base.texture.data.buffer.A8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.texture.Texture

abstract class FontTextureArray(
    val context: RenderContext,
    val resolution: Int,
    val compression: FontCompressions,
) : TextureArray {
    protected val textures: MutableSet<Texture> = mutableSetOf()
    private val lock = Lock.lock()
    var state: TextureArrayStates = TextureArrayStates.PREPARING
        protected set

    operator fun plusAssign(texture: Texture) = push(texture)

    fun push(texture: Texture) {
        if (state != TextureArrayStates.PREPARING) throw IllegalStateException("Already loaded!")
        if (texture.state != TextureStates.LOADED) {
            DefaultIOPool += ThreadPoolRunnable(forcePool = true, priority = HIGH) { texture.load(context) }
        }
        lock.lock()
        textures += texture
        lock.unlock()
    }

    /** Drops every texture, so fonts rebuilt after a pack change can push theirs and load and upload again */
    open fun clear() {
        lock.lock()
        textures.clear()
        lock.unlock()
        state = TextureArrayStates.PREPARING
    }

    companion object {

        /** Glyph textures as RGBA: colored glyphs keep their colors, grayscale coverage goes into all four channels */
        fun rgba(buffer: TextureBuffer): RGBA8Buffer {
            if (buffer is RGBA8Buffer) return buffer
            val output = RGBA8Buffer(buffer.size)
            if (buffer is A8Buffer) {
                val pixels = buffer.size.x * buffer.size.y
                val coverage = ByteArray(pixels).also { buffer.data.get(0, it) }
                val rgba = ByteArray(pixels * 4)
                for (index in 0 until pixels) {
                    val value = coverage[index]
                    rgba[index * 4] = value; rgba[index * 4 + 1] = value; rgba[index * 4 + 2] = value; rgba[index * 4 + 3] = value
                }
                output.data.put(0, rgba)
                return output
            }
            for (y in 0 until buffer.size.y) {
                for (x in 0 until buffer.size.x) {
                    val coverage = buffer.getA(x, y)
                    output.setRGBA(x, y, coverage, coverage, coverage, coverage)
                }
            }
            return output
        }
    }
}
