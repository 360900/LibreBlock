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

package org.libreblock.gui.rendering.light

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.shader.AbstractShader
import org.libreblock.gui.rendering.shader.types.LightShader
import org.libreblock.gui.rendering.system.base.RenderSystem
import org.libreblock.gui.rendering.system.base.buffer.GpuBufferStates
import org.libreblock.gui.rendering.system.base.buffer.uniform.FloatUniformBuffer
import java.lang.reflect.Proxy
import java.nio.FloatBuffer

class LightmapBufferTest {

    private class Buffer(override val data: FloatBuffer) : FloatUniformBuffer {
        override var state = GpuBufferStates.PREPARING
        var used = 0
        var unloads = 0
        override fun init() {
            state = GpuBufferStates.INITIALIZED
        }

        override fun unload() {
            unloads++
            state = GpuBufferStates.UNLOADED
        }

        override fun upload() = Unit
        override fun upload(start: Int, end: Int) = Unit
        override fun use(shader: AbstractShader, bufferName: String) {
            check(state == GpuBufferStates.INITIALIZED) { "Not uploaded" }
            used++
        }
    }

    private fun system() = Proxy.newProxyInstance(RenderSystem::class.java.classLoader, arrayOf(RenderSystem::class.java)) { _, method, args ->
        if (method.name == "createFloatUniformBuffer") Buffer(args[0] as FloatBuffer) else throw UnsupportedOperationException(method.name)
    } as RenderSystem

    private val shader = Proxy.newProxyInstance(LightShader::class.java.classLoader, arrayOf(LightShader::class.java)) { _, method, _ -> throw UnsupportedOperationException(method.name) } as LightShader

    /** Cancelling before light initialization still runs play teardown (ui/screens 28). */
    @Test
    fun `cancel before init releases neither an uninitialized buffer nor the previous world's buffer`() {
        val lightmap = LightmapBuffer(system())
        val first = lightmap.buffer as Buffer
        lightmap.unload()
        assertEquals(0, first.unloads)

        lightmap.init()
        lightmap.unload()
        lightmap.unload()
        assertEquals(1, first.unloads)

        lightmap.init()
        val next = lightmap.buffer as Buffer
        assertNotSame(first, next)
        lightmap.unload()
        assertEquals(1, next.unloads)
    }

    @Test
    fun `shader reload after leaving the world binds nothing`() {
        val lightmap = LightmapBuffer(system())
        lightmap.init()
        lightmap.use(shader, "uLightMapBuffer")
        val first = lightmap.buffer as Buffer
        assertEquals(1, first.used)
        lightmap.unload()
        lightmap.use(shader, "uLightMapBuffer")
        assertEquals(1, first.used)
        lightmap.init()
        assertNotSame(first, lightmap.buffer)
        lightmap.use(shader, "uLightMapBuffer")
        assertEquals(1, (lightmap.buffer as Buffer).used)
    }
}
