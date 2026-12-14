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

package org.libreblock.gui.rendering.light

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.shader.types.LightShader
import org.libreblock.gui.rendering.system.base.RenderSystem
import org.libreblock.gui.rendering.system.base.buffer.GpuBufferStates
import org.lwjgl.system.MemoryUtil.memAllocFloat

class LightmapBuffer(private val system: RenderSystem) {
    var buffer = createBuffer()
    private var upload = false

    private fun createBuffer() = system.createFloatUniformBuffer(memAllocFloat(UNIFORM_BUFFER_SIZE))

    fun init() {
        if (buffer.state == GpuBufferStates.UNLOADED) {
            buffer = createBuffer()
        }
        // Set Alpha for all of them
        for (i in 0 until UNIFORM_BUFFER_SIZE / 4) {
            buffer.data.put(i * 4 + 3, 1.0f)
        }
        buffer.init()
        buffer.upload()
    }

    operator fun set(sky: Int, block: Int, color: Vec3f) {
        val index = ((sky shl 4) or block) * 4

        if (upload || buffer.data.get(index + 0) != color.x) {
            buffer.data.put(index + 0, color.x)
            upload = true
        }
        if (upload || buffer.data.get(index + 1) != color.y) {
            buffer.data.put(index + 1, color.y)
            upload = true
        }
        if (upload || buffer.data.get(index + 2) != color.z) {
            buffer.data.put(index + 2, color.z)
            upload = true
        }
    }

    operator fun get(sky: Int, block: Int) = get((sky shl 4) or block)
    operator fun get(light: Int): RGBColor {
        val offset = light * 4
        return RGBColor(buffer.data.get(offset + 0), buffer.data.get(offset + 1), buffer.data.get(offset + 2))
    }

    fun color(sky: Int, block: Int): FloatArray {
        val offset = ((sky shl 4) or block) * 4
        return floatArrayOf(buffer.data.get(offset + 0), buffer.data.get(offset + 1), buffer.data.get(offset + 2))
    }

    fun upload() {
        if (!upload) {
            return
        }
        buffer.upload()
        upload = false
    }

    /** Nothing to bind once the world left and unloaded the buffer, e.g. when a pack reload after leaving a server reloads every shader; [init] makes a new one */
    fun use(shader: LightShader, name: String) {
        if (buffer.state == GpuBufferStates.UNLOADED) return
        buffer.use(shader, name)
    }

    fun unload() {
        // A cancelled attach can roll back before init, even after a previous world unloaded.
        if (buffer.state == GpuBufferStates.INITIALIZED) buffer.unload()
    }


    private companion object {
        private const val UNIFORM_BUFFER_SIZE = LightLevel.LEVELS * LightLevel.LEVELS * 4 // skyLight * blockLight * RGBA
    }
}
