/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package org.libreblock.gui.rendering.util.mesh

import de.bixilon.kutil.collections.primitive.floats.FloatList
import de.bixilon.kutil.collections.primitive.floats.HeapFloatList
import de.bixilon.kutil.collections.primitive.ints.HeapIntList
import de.bixilon.kutil.collections.primitive.ints.IntList
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.skeletal.mesh.SkeletalMesh
import org.libreblock.gui.rendering.system.base.buffer.GpuBufferStates
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.buffer.vertex.VertexBuffer
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.test.ITUtil.allocate
import org.libreblock.util.collections.MemoryOptions.allocateFloat
import org.libreblock.util.collections.MemoryOptions.allocateInt
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertThrows
import org.testng.annotations.Test

/** Without a GL context every GL call throws (an error from LWJGL), so uploads fail at their first call. */
@Test(groups = ["rendering"])
class MeshCleanupTest {

    private class Floats(private val failArray: Boolean = false) : FloatList by HeapFloatList(4) {
        var freed = 0
        override fun toArray(): FloatArray = if (failArray) throw IllegalStateException("toArray") else FloatArray(0)
        override fun free() {
            freed++
        }
    }

    private class Ints(private val failFree: Boolean = false) : IntList by HeapIntList(4) {
        var freed = 0
        override val isEmpty get() = false
        override fun toArray(): IntArray = throw IllegalStateException("toArray")
        override fun free() {
            freed++
            if (failFree) throw IllegalStateException("free")
        }
    }

    private fun gl() = OpenGlRenderSystem(RenderContext::class.java.allocate())

    fun `a failing toArray still frees the builder lists`() {
        val mesh = SkeletalMesh(EntityRendererTestUtil.createContext())
        val data = Floats(failArray = true)
        val index = Ints()
        mesh._data = data
        mesh._index = index
        assertThrows(IllegalStateException::class.java) { mesh.bake() }
        assertEquals(data.freed, 1)
        assertEquals(index.freed, 1)
        assertNull(mesh._data)
        assertNull(mesh._index)
    }

    fun `a failing index free still frees the data`() {
        val mesh = SkeletalMesh(EntityRendererTestUtil.createContext())
        val data = Floats()
        val index = Ints(failFree = true)
        mesh._data = data
        mesh._index = index
        assertThrows(IllegalStateException::class.java) { mesh.drop() }
        assertEquals(data.freed, 1)
        assertNull(mesh._data)
        assertNull(mesh._index)
    }

    fun `a mesh whose upload fails partway drops its buffer`() {
        val mesh = Mesh(gl().createVertexBuffer(SkeletalMesh.SkeletalMeshStruct, allocateFloat(7), PrimitiveTypes.TRIANGLE, allocateInt(3), false))
        assertThrows(Throwable::class.java) { mesh.load() }
        assertEquals(mesh.state, MeshStates.UNLOADED)
        assertEquals(mesh.buffer.state, GpuBufferStates.UNLOADED)
        mesh.dispose()
        mesh.drop()
    }

    fun `a failing buffer release still unloads the mesh once`() {
        var unloads = 0
        val dummy = DummyVertexBuffer(EntityRendererTestUtil.createContext().system as DummyRenderSystem, SkeletalMesh.SkeletalMeshStruct)
        val mesh = Mesh(object : VertexBuffer by dummy {
            override fun unload() {
                unloads++
                throw IllegalStateException("unload")
            }
        })
        mesh.load()
        assertThrows(IllegalStateException::class.java) { mesh.unload() }
        mesh.dispose()
        assertEquals(mesh.state, MeshStates.UNLOADED)
        assertEquals(unloads, 1)
    }

    fun `failed uniform and texel uploads release their binding and data once`() {
        val system = gl()
        val uniform = system.createFloatUniformBuffer(allocateFloat(4))
        val texel = system.createTexelBuffer(allocateInt(4), false)
        assertThrows(Throwable::class.java) { uniform.init() }
        assertThrows(Throwable::class.java) { texel.init() }
        repeat(2) {
            uniform.drop()
            texel.drop()
        }
        assertEquals(texel.state, GpuBufferStates.UNLOADED)
        assertEquals(system.createFloatUniformBuffer(allocateFloat(4)).apply { drop() }.bindingIndex, uniform.bindingIndex)
    }
}
