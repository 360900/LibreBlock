/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.util.mesh

import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.system.base.buffer.GpuBufferStates
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.buffer.vertex.VertexBuffer
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import kotlin.test.assertEquals

class MeshTest {

    @Test
    fun `dispose drops preparing mesh`() {
        val buffer = TestVertexBuffer()
        val mesh = Mesh(buffer)

        mesh.dispose()
        mesh.dispose()

        assertEquals(1, buffer.drops)
        assertEquals(0, buffer.unloads)
        assertEquals(MeshStates.UNLOADED, mesh.state)
    }

    @Test
    fun `dispose unloads loaded mesh`() {
        val buffer = TestVertexBuffer()
        val mesh = Mesh(buffer).apply { load() }

        mesh.dispose()
        mesh.dispose()

        assertEquals(0, buffer.drops)
        assertEquals(1, buffer.unloads)
        assertEquals(MeshStates.UNLOADED, mesh.state)
    }

    private class TestVertexBuffer : VertexBuffer {
        override var state = GpuBufferStates.PREPARING
        var drops = 0
        var unloads = 0

        override val vertices = 1
        override val primitive = PrimitiveTypes.QUAD
        override val struct: MeshStruct get() = error("unused")
        override var held: List<DynamicTexture> = emptyList()

        override fun init() {
            state = GpuBufferStates.INITIALIZED
        }

        override fun draw() = Unit

        override fun draw(first: Int, count: Int) = Unit

        override fun drawInstanced(instances: Int) = Unit

        override fun updateIndices(indices: IntArray) = Unit

        override fun drop() {
            drops++
            state = GpuBufferStates.UNLOADED
        }

        override fun unload() {
            unloads++
            state = GpuBufferStates.UNLOADED
        }
    }
}
