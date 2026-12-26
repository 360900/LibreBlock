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

package org.libreblock.gui.rendering.chunk.entities

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.skeletal.SkeletalBatch
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalTransform
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.integrated.PositionOnlyMeshStruct
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Block entity draws keep their batching order, render state and packed data across frames. */
@Test(groups = ["block_entity_rendering"])
class BlockEntitySkeletalBatchTest {
    private class Scene {
        val context = EntityRendererTestUtil.createContext()
        val system = context.system as DummyRenderSystem
        private val buffers = HashMap<Int, DummyVertexBuffer>()

        init {
            context.skeletal.batch.load()
        }

        fun model(transformCount: Int = 1): BakedSkeletalModel {
            val buffer = DummyVertexBuffer(system, PositionOnlyMeshStruct)
            val model = BakedSkeletalModel(Mesh(buffer).apply { load() }, BakedSkeletalTransform(0, Vec3f.EMPTY, emptyMap()), transformCount, emptyMap())
            buffers[System.identityHashCode(model.mesh.buffer)] = buffer
            return model
        }

        fun instance(model: BakedSkeletalModel): SkeletalInstance = model.createInstance(context).apply { load() }

        fun bufferOf(model: BakedSkeletalModel): DummyVertexBuffer = buffers.getValue(System.identityHashCode(model.mesh.buffer))
    }

    fun `equal materials draw in one call and reuse packed arrays across frames`() {
        val scene = Scene()
        val model = scene.model()
        val batch = scene.context.skeletal.blockEntityBatch
        val instances = List(100) { scene.instance(model) }
        val packed = List(100) { PackedInstance() }
        val material = SkeletalBatch.Material(instances[0], false, 0, null, false, false, false, false, pattern = false, solid = true)

        batch.begin()
        for (index in instances.indices) batch.submit(material, instances[index], packed[index], LightLevel.MAX, ChatColors.WHITE.rgb())
        batch.end()
        val buffer = scene.bufferOf(model)
        assertEquals(buffer.instanced, listOf(100), "one draw holds all 100 equal instances")
        val first = packed.map { it.data!! }
        assertTrue(first.all { it.size == (material.transforms + 1) * 16 })

        buffer.instanced.clear()
        batch.begin()
        for (index in instances.indices) batch.submit(material, instances[index], packed[index], LightLevel.MAX, ChatColors.WHITE.rgb())
        batch.end()
        assertEquals(buffer.instanced, listOf(100))
        for (index in packed.indices) assertSame(packed[index].data, first[index], "packed data is reused across frames")
    }

    fun `packed data is rewritten when the transform changes`() {
        val scene = Scene()
        val model = scene.model()
        val batch = scene.context.skeletal.blockEntityBatch
        val instance = scene.instance(model)
        val packed = PackedInstance()
        val material = SkeletalBatch.Material(instance, false, 0, null, false, false, false, false, pattern = false, solid = true)

        batch.begin()
        batch.submit(material, instance, packed, LightLevel.MAX, ChatColors.WHITE.rgb())
        val initial = packed.data!!
        val before = initial.copyOf()
        batch.end()

        instance.transform.matrix.translateAssign(Vec3f(1.0f, 2.0f, 3.0f))
        batch.begin()
        batch.submit(material, instance, packed, LightLevel.MAX, ChatColors.WHITE.rgb())
        batch.end()
        assertSame(packed.data, initial, "same array")
        assertNotEquals(packed.data!!.toList(), before.toList(), "new transform is packed into the reused array")
    }

    fun `posing a second draw before flushing leaves the first pose queued`() {
        val scene = Scene()
        val instance = scene.instance(scene.model())
        val batch = scene.context.skeletal.blockEntityBatch
        val packed = PackedInstance()
        val material = SkeletalBatch.Material(instance, false, 0, null, false, false, false, false)
        batch.begin()
        try {
            batch.submit(material, instance, packed, LightLevel.MAX, ChatColors.WHITE.rgb())
            val first = packed.data!!
            val original = first.copyOf()
            instance.transform.matrix.translateAssign(Vec3f(1.0f, 2.0f, 3.0f))
            batch.submit(material, instance, packed, LightLevel.MAX, ChatColors.WHITE.rgb())
            assertEquals(first.toList(), original.toList())
            assertNotEquals(packed.data!!.toList(), original.toList())
        } finally {
            batch.end()
        }
    }

    fun `opaque draws first and ordered layers keep their order across equal entities`() {
        val scene = Scene()
        val opaqueModel = scene.model()
        val baseModel = scene.model()
        val layerModel = scene.model()
        val batch = scene.context.skeletal.blockEntityBatch
        val opaque = List(2) { scene.instance(opaqueModel) }
        val base = List(2) { scene.instance(baseModel) }
        val layer = List(2) { scene.instance(layerModel) }
        val calls = ArrayList<DummyVertexBuffer>()
        scene.system.onDraw = { calls += it as DummyVertexBuffer }
        val packed = List(8) { PackedInstance() }
        batch.begin()
        batch.submit(SkeletalBatch.Material(opaque[0], false, 0, null, false, false, false, false, pattern = false, solid = true), opaque[0], packed[0], LightLevel.MAX, ChatColors.WHITE.rgb())
        batch.submit(SkeletalBatch.Material(layer[0], false, 0, null, false, false, false, false, pattern = true, solid = false), layer[0], packed[1], LightLevel.MAX, ChatColors.WHITE.rgb(), order = 2)
        batch.submit(SkeletalBatch.Material(opaque[1], false, 0, null, false, false, false, false, pattern = false, solid = true), opaque[1], packed[2], LightLevel.MAX, ChatColors.WHITE.rgb())
        batch.submit(SkeletalBatch.Material(base[0], false, 0, null, false, false, false, false, pattern = true, solid = false), base[0], packed[3], LightLevel.MAX, ChatColors.WHITE.rgb(), order = 1)
        batch.submit(SkeletalBatch.Material(base[1], false, 0, null, false, false, false, false, pattern = true, solid = false), base[1], packed[4], LightLevel.MAX, ChatColors.WHITE.rgb(), order = 1)
        batch.submit(SkeletalBatch.Material(layer[1], false, 0, null, false, false, false, false, pattern = true, solid = false), layer[1], packed[5], LightLevel.MAX, ChatColors.WHITE.rgb(), order = 2)
        batch.end()
        scene.system.onDraw = null
        assertEquals(calls, listOf(scene.bufferOf(opaqueModel), scene.bufferOf(baseModel), scene.bufferOf(layerModel)))
        assertEquals(scene.bufferOf(opaqueModel).instanced, listOf(2))
        assertEquals(scene.bufferOf(baseModel).instanced, listOf(2))
        assertEquals(scene.bufferOf(layerModel).instanced, listOf(2))
    }

    fun `flush ends a run and later draws keep the new order`() {
        val scene = Scene()
        val first = scene.model()
        val second = scene.model()
        val batch = scene.context.skeletal.blockEntityBatch
        val calls = ArrayList<DummyVertexBuffer>()
        scene.system.onDraw = { calls += it as DummyVertexBuffer }
        val packed = PackedInstance()
        val a = scene.instance(first)
        val b = scene.instance(second)
        batch.begin()
        batch.submit(SkeletalBatch.Material(a, false, 0, null, false, false, false, false, pattern = false, solid = true), a, packed, LightLevel.MAX, ChatColors.WHITE.rgb())
        batch.flush()
        assertEquals(calls, listOf(scene.bufferOf(first)))
        batch.submit(SkeletalBatch.Material(b, false, 0, null, false, false, false, false, pattern = false, solid = true), b, packed, LightLevel.MAX, ChatColors.WHITE.rgb())
        batch.end()
        scene.system.onDraw = null
        assertEquals(calls, listOf(scene.bufferOf(first), scene.bufferOf(second)))
    }

    fun `solid and pattern materials set the render state of the batch`() {
        val scene = Scene()
        val solidModel = scene.model()
        val patternModel = scene.model()
        val batch = scene.context.skeletal.blockEntityBatch
        val solidInstance = scene.instance(solidModel)
        val patternInstance = scene.instance(patternModel)
        val state = ArrayList<Triple<Boolean, Boolean, Boolean>>()
        val cutouts = ArrayList<Float>()
        val perFace = ArrayList<Boolean>()
        val shader = scene.context.skeletal.batch.shader
        val native = shader.native as org.libreblock.gui.rendering.system.dummy.shader.DummyNativeShader
        scene.system.onDraw = {
            val settings = scene.system.settings
            state += Triple(settings.blending, settings.faceCulling, settings.depthMask)
            cutouts += shader.cutout
            perFace += native.booleans["uPerFaceLight"] ?: true
        }
        val packed = PackedInstance()
        batch.begin()
        batch.submit(SkeletalBatch.Material(solidInstance, false, 0, null, false, false, false, false, pattern = false, solid = true), solidInstance, packed, LightLevel.MAX, ChatColors.WHITE.rgb())
        batch.submit(SkeletalBatch.Material(patternInstance, false, 0, null, false, false, false, false, pattern = true, solid = false), patternInstance, packed, LightLevel.MAX, ChatColors.WHITE.rgb(), order = 1)
        batch.end()
        scene.system.onDraw = null
        assertEquals(state, listOf(Triple(false, true, true), Triple(true, true, false)))
        assertEquals(cutouts, listOf(0.0f, 0.0f))
        assertEquals(perFace, listOf(false, false))
    }

    fun `pending is only set while draws are queued`() {
        val scene = Scene()
        val model = scene.model()
        val instance = scene.instance(model)
        val batch = scene.context.skeletal.blockEntityBatch
        val packed = PackedInstance()
        val material = SkeletalBatch.Material(instance, false, 0, null, false, false, false, false, pattern = false, solid = true)
        batch.begin()
        assertEquals(batch.pending, false)
        batch.submit(material, instance, packed, LightLevel.MAX, ChatColors.WHITE.rgb())
        assertEquals(batch.pending, true)
        batch.flush()
        assertEquals(batch.pending, false)
        batch.end()
        assertEquals(batch.pending, false)
    }

    fun `submit outside an active batch draws nothing and reports false`() {
        val scene = Scene()
        val model = scene.model()
        val instance = scene.instance(model)
        val packed = PackedInstance()
        val drawn = ArrayList<DummyVertexBuffer>()
        scene.system.onDraw = { drawn += it as DummyVertexBuffer }
        val result = scene.context.skeletal.blockEntityBatch.submit(
            SkeletalBatch.Material(instance, false, 0, null, false, false, false, false, pattern = false, solid = true),
            instance,
            packed,
            LightLevel.MAX,
            ChatColors.WHITE.rgb(),
        )
        scene.system.onDraw = null
        assertEquals(result, false)
        assertTrue(drawn.isEmpty())
        assertNull(packed.data)
    }

    fun `a nested begin is rejected and ending an inactive batch is harmless`() {
        val scene = Scene()
        val batch = scene.context.skeletal.blockEntityBatch
        batch.end()
        batch.begin()
        try {
            expectThrows { batch.begin() }
        } finally {
            batch.end()
        }
    }

    private fun expectThrows(block: () -> Unit) {
        try {
            block()
        } catch (_: IllegalStateException) {
            return
        }
        throw AssertionError("expected IllegalStateException")
    }
}
