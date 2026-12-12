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

import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.system.base.buffer.GpuBufferStates
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyTexelBuffer
import org.libreblock.test.ITUtil.allocate
import org.libreblock.util.collections.MemoryOptions
import org.testng.Assert.assertEquals
import org.testng.Assert.assertThrows
import org.testng.annotations.Test

@Test(groups = ["rendering"])
class TexelBufferTest {
    private val system = DummyRenderSystem(RenderContext::class.java.allocate())

    private fun create(vararg ints: Int) = system.createTexelBuffer(MemoryOptions.allocateInt(ints.size).apply { put(ints).flip() }) as DummyTexelBuffer

    fun `four ints per texel`() {
        val buffer = create(1, 2, 3, 4, 5, 6, 7, -8)
        assertEquals(buffer.texels, 2)
        assertEquals(buffer.texel(1), intArrayOf(5, 6, 7, -8))
    }

    fun `update replaces texels of an uploaded buffer`() {
        val buffer = create(*IntArray(12))
        assertThrows(IllegalStateException::class.java) { buffer.update(1, intArrayOf(1, 2, 3, 4)) }
        buffer.init()
        buffer.update(1, intArrayOf(1, 2, 3, 4, 5, 6, 7, 8))
        assertEquals(buffer.texel(0), IntArray(4))
        assertEquals(buffer.texel(1), intArrayOf(1, 2, 3, 4))
        assertEquals(buffer.texel(2), intArrayOf(5, 6, 7, 8))
    }

    fun `bind needs an uploaded buffer`() {
        val buffer = create(0, 0, 0, 0)
        assertThrows(IllegalStateException::class.java) { buffer.bind(3) }
        buffer.init()
        buffer.bind(3)
        assertEquals(buffer.unit, 3)
    }

    fun `states`() {
        val dropped = create(0, 0, 0, 0)
        dropped.drop()
        assertEquals(dropped.state, GpuBufferStates.UNLOADED)

        val loaded = create(0, 0, 0, 0)
        loaded.init()
        assertEquals(loaded.state, GpuBufferStates.INITIALIZED)
        assertThrows(IllegalStateException::class.java) { loaded.drop() }
        loaded.unload()
        assertEquals(loaded.state, GpuBufferStates.UNLOADED)
    }

    fun `quads are counted`() {
        val before = system.drawnQuads
        system.drawQuads(5)
        assertEquals(system.drawnQuads - before, 5L)
    }
}
