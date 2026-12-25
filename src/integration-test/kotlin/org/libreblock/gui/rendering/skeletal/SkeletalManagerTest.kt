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

package org.libreblock.gui.rendering.skeletal

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalTransform
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.system.base.RenderSystem
import org.libreblock.gui.rendering.system.base.buffer.GpuBufferStates
import org.libreblock.gui.rendering.system.base.buffer.uniform.FloatUniformBuffer
import org.libreblock.gui.rendering.system.dummy.buffer.uniform.DummyFloatUniformBuffer
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.annotations.DataProvider
import org.testng.annotations.Test
import java.nio.FloatBuffer

class SkeletalManagerTest {
    /** A join undone right after the step that created it unloads it */
    @Test(groups = ["rendering", "skeletal"])
    fun `a new manager can be unloaded at once`() {
        val context = EntityRendererTestUtil.createContext()
        val states = ArrayList<GpuBufferStates>()
        context::system.forceSet(object : RenderSystem by context.system {
            override fun createFloatUniformBuffer(data: FloatBuffer): FloatUniformBuffer = object : FloatUniformBuffer by DummyFloatUniformBuffer(data) {
                override var state = GpuBufferStates.PREPARING
                    private set

                override fun init() {
                    check(state == GpuBufferStates.PREPARING) { "Already initialized" }
                    state = GpuBufferStates.INITIALIZED
                    states += state
                }

                override fun unload() {
                    check(state == GpuBufferStates.INITIALIZED) { "Not uploaded" }
                    state = GpuBufferStates.UNLOADED
                    states += state
                }
            }
        })
        SkeletalManager(context).unload()
        assertEquals(states, listOf(GpuBufferStates.INITIALIZED, GpuBufferStates.INITIALIZED, GpuBufferStates.UNLOADED, GpuBufferStates.UNLOADED))
    }

    @DataProvider
    fun transformCounts() = arrayOf(0, 1, 7, 63, SkeletalManager.MAX_TRANSFORMS)

    @Test(groups = ["rendering", "skeletal"], dataProvider = "transformCounts")
    fun `upload covers exactly the packed matrices in transform id order`(count: Int) {
        // Visit siblings backwards so neither traversal order nor the final buffer position gives the upload range.
        val children = (count - 1 downTo 1).associate { it.toString() to BakedSkeletalTransform(it, Vec3f.EMPTY, emptyMap()) }
        val root = BakedSkeletalTransform(0, Vec3f.EMPTY, children)
        val model = BakedSkeletalModel(Mesh::class.java.allocate(), root, count, emptyMap())
        val instance = model.createInstance(RenderContext::class.java.allocate())
        for (node in instance.transform.children.values + instance.transform) {
            for (i in 0 until 16) node.matrix._0.array[i] = (node.id * 16 + i + 1).toFloat()
        }

        val expected = FloatArray(count * 16) { (it + 1).toFloat() }
        val data = FloatBuffer.allocate(SkeletalManager.MAX_TRANSFORMS * Mat4f.LENGTH)
        val buffer = object : FloatUniformBuffer by DummyFloatUniformBuffer(data) {
            var uploads = 0

            override fun upload() = error("Expected a ranged upload")

            override fun upload(start: Int, end: Int) = error("Earlier draws still read this range")

            override fun stream(count: Int) {
                uploads++
                assertEquals(count, expected.size)
                val actual = FloatArray(expected.size)
                data.get(0, actual)
                assertEquals(actual, expected)
            }
        }
        val manager = SkeletalManager::class.java.allocate()
        manager::buffer.forceSet(buffer)
        manager.upload(instance)
        assertEquals(buffer.uploads, if (count == 0) 0 else 1)
        if (count == 0) assertEquals(buffer.data.position(), 0)
    }
}
