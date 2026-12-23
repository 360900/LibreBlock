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

package org.libreblock.gui.rendering.models.item

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import com.sun.management.ThreadMXBean
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.camera.view.person.FirstPersonView
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.renderer.MeshBlockEntityRenderer
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.feature.block.BlockMeshBuilder
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.lang.management.ManagementFactory

@Test(groups = ["rendering"])
class ItemMeshSortingTest {
    private object Texture : ShaderTexture {
        override val shaderId: Int = 1
        override val transparency: TextureTransparencies = TextureTransparencies.OPAQUE
        override fun transformUV(uv: Vec2f) = uv
        override fun transformUV(u: Float, v: Float) = PackedUV(u, v)
        override fun transformU(u: Float) = u
        override fun transformV(v: Float) = v
        override fun transformUV(uv: PackedUV) = uv
    }

    private fun plane(z: Float) = ItemQuad(
        floatArrayOf(0.0f, 0.0f, z, 1.0f, 0.0f, z, 1.0f, 1.0f, z, 0.0f, 1.0f, z),
        FloatArray(8),
        Directions.SOUTH,
        texture = Texture,
    )

    private fun planeX(x: Float) = ItemQuad(
        floatArrayOf(x, 0.0f, 0.0f, x, 0.0f, 1.0f, x, 1.0f, 1.0f, x, 1.0f, 0.0f),
        FloatArray(8),
        Directions.EAST,
        texture = Texture,
    )

    private val stack = ItemStack(object : Item(minecraft("test")) {})

    private fun build(context: org.libreblock.gui.rendering.RenderContext, state: ItemRenderState): SortedItemMesh {
        val builder = BlockMeshBuilder(context, emission = true)
        ItemStackDrawer.world(context, state, stack, Vec3f.EMPTY, builder, diffuse = true)
        val mesh = builder.bake()
        assertTrue(mesh is SortedItemMesh)
        mesh.load()
        return mesh as SortedItemMesh
    }

    private fun cachedMesh(renderType: ItemLayerRenderType, zs: List<Float>): SortedItemMesh {
        val context = EntityRendererTestUtil.createContext()
        val state = ItemRenderState(DisplayContext.NONE)
        for (z in zs) state.add(ItemRenderState.Layer(quads = listOf(plane(z)), renderType = renderType))
        return build(context, state)
    }

    private fun SortedItemMesh.drawn(axis: Int): List<Float> {
        val buffer = buffer as DummyVertexBuffer
        val stride = buffer.struct.floats
        return buffer.indices.toList().chunked(4).map { quad -> buffer.data[quad[0] * stride + axis] }
    }

    private fun SortedItemMesh.drawnZ() = drawn(2)

    @Test
    fun `the same cached item mesh sorts for each view`() {
        val mesh = cachedMesh(ItemLayerRenderType.TRANSLUCENT, listOf(2.0f, 4.0f, 3.0f))
        val identity = MMat4f().unsafe
        val moved = MMat4f().apply { translateAssign(Vec3f(0.0f, 0.0f, -10.0f)) }.unsafe

        ItemStackDrawer.drawMesh(mesh, identity)
        assertEquals(mesh.drawnZ(), listOf(3.5f, 2.5f, 1.5f))

        ItemStackDrawer.drawMesh(mesh, moved)
        assertEquals(mesh.drawnZ(), listOf(1.5f, 2.5f, 3.5f))

        ItemStackDrawer.drawMesh(mesh, identity)
        assertEquals(mesh.drawnZ(), listOf(3.5f, 2.5f, 1.5f))
    }

    @Test
    fun `equal distances keep their order`() {
        val mesh = cachedMesh(ItemLayerRenderType.TRANSLUCENT, listOf(2.0f, -1.0f))
        ItemStackDrawer.drawMesh(mesh, MMat4f().unsafe)
        assertEquals(mesh.drawnZ(), listOf(1.5f, -1.5f))
    }

    @Test
    fun `quad offsets are part of the sort centres`() {
        val context = EntityRendererTestUtil.createContext()
        val state = ItemRenderState(DisplayContext.NONE)
        state.add(ItemRenderState.Layer(quads = listOf(plane(2.0f)), renderType = ItemLayerRenderType.TRANSLUCENT))
        state.add(ItemRenderState.Layer(quads = listOf(plane(4.0f)), renderType = ItemLayerRenderType.TRANSLUCENT))
        val builder = BlockMeshBuilder(context, emission = true)
        ItemStackDrawer.world(context, state, stack, Vec3f(0.0f, 0.0f, -5.0f), builder, diffuse = true)
        val mesh = builder.bake() as SortedItemMesh
        mesh.load()
        ItemStackDrawer.drawMesh(mesh, MMat4f().unsafe)
        assertEquals(mesh.drawnZ(), listOf(-3.5f, -1.5f))
    }

    @Test
    fun `opaque item meshes keep their quad order`() {
        val context = EntityRendererTestUtil.createContext()
        val state = ItemRenderState(DisplayContext.NONE)
        for (z in listOf(2.0f, 4.0f)) state.add(ItemRenderState.Layer(quads = listOf(plane(z))))
        val builder = BlockMeshBuilder(context, emission = true)
        ItemStackDrawer.world(context, state, stack, Vec3f.EMPTY, builder, diffuse = true)
        val mesh = builder.bake()
        assertFalse(mesh is SortedItemMesh)
        mesh.load()
        val buffer = mesh.buffer as DummyVertexBuffer
        val stride = buffer.struct.floats
        val zs = buffer.indices.toList().chunked(4).map { quad -> buffer.data[quad[0] * stride + 2] }
        assertEquals(zs, listOf(1.5f, 3.5f))
    }

    @Test
    fun `a world caller sorts from the camera eye relative to its offset`() {
        val context = EntityRendererTestUtil.createContext()
        context::thread.forceSet(Thread.currentThread())
        val session = context.requireSession()
        val offset = BlockPosition(256, 0, 0)
        context.camera.offset::offset.forceSet(DataObserver(offset))
        (context.camera.view.view as FirstPersonView).eyePosition = Vec3d(266.0, 0.5, 0.0)
        val state = ItemRenderState(DisplayContext.NONE)
        state.add(ItemRenderState.Layer(quads = listOf(planeX(1.0f)), renderType = ItemLayerRenderType.TRANSLUCENT))
        state.add(ItemRenderState.Layer(quads = listOf(planeX(13.0f)), renderType = ItemLayerRenderType.TRANSLUCENT))
        val mesh = build(context, state)
        val blockState = session.registries.block[minecraft("stone")]!!.states.default
        val entity = object : BlockEntity(session, offset, blockState) {}
        val renderer = object : MeshBlockEntityRenderer<BlockEntity>(entity, context) {
            override fun draw(system: BlockEntityRenderSystem) = Unit
            fun draw(item: ItemMesh, matrix: Mat4f) = drawItem(item, matrix, LightLevel.MAX)
            fun matrix(position: BlockPosition = entity.position): Mat4f = cameraMatrix(position).unsafe
        }
        val item = MeshBlockEntityRenderer.ItemMesh(mesh, Mat4f(), Vec3f.EMPTY, Vec3f.EMPTY, diffuse = true)
        try {
            renderer.draw(item, renderer.matrix())
            assertEquals(mesh.drawn(0), listOf(0.5f, 12.5f))
        } finally {
            BlockEntityRenderSystem.unload(context)
        }
    }

    @Test
    fun `sorting a moving item does not allocate`() {
        val context = EntityRendererTestUtil.createContext()
        context.camera.offset::offset.forceSet(DataObserver(BlockPosition()))
        (context.camera.view.view as FirstPersonView).eyePosition = Vec3d(0.5, 0.5, -10.0)
        val state = ItemRenderState(DisplayContext.NONE)
        for (z in 0 until 256) state.add(ItemRenderState.Layer(quads = listOf(plane(z.toFloat())), renderType = ItemLayerRenderType.TRANSLUCENT))
        val mesh = build(context, state)
        val views = Array(2) { MMat4f().apply { translateAssign(Vec3f(0.0f, 0.1f * it, 0.0f)) }.unsafe }
        fun draw(count: Int) {
            for (index in 0 until count) ItemStackDrawer.drawMesh(mesh, context, views[index and 1])
        }
        draw(100)
        assertEquals(mesh.drawnZ().first(), 255.0f - 0.5f)

        val threads = ManagementFactory.getThreadMXBean() as ThreadMXBean
        val thread = Thread.currentThread().threadId()
        val start = threads.getThreadAllocatedBytes(thread)
        draw(1000)
        val perDraw = (threads.getThreadAllocatedBytes(thread) - start) / 1000
        assertTrue(perDraw < 64, "$perDraw bytes per draw")
    }

    @Test
    fun `baking with extra unresorted quads fails`() {
        val context = EntityRendererTestUtil.createContext()
        val state = ItemRenderState(DisplayContext.NONE)
        state.add(ItemRenderState.Layer(quads = listOf(plane(2.0f)), renderType = ItemLayerRenderType.TRANSLUCENT))
        val builder = BlockMeshBuilder(context, emission = true)
        ItemStackDrawer.world(context, state, stack, Vec3f.EMPTY, builder, diffuse = true)
        builder.addQuad(Vec3f.EMPTY, plane(1.0f).positions, PackedUVArray(FloatArray(4)), Texture, 0xFF, RGBColor(0xFFFFFF), intArrayOf())
        var failed = false
        try {
            builder.bake()
        } catch (_: IllegalStateException) {
            failed = true
        } finally {
            builder.drop()
        }
        assertTrue(failed)
    }
}
