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

package org.libreblock.gui.rendering.chunk.entities.renderer.beam

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.camera.view.CameraView
import org.libreblock.gui.rendering.camera.view.ViewManager
import org.libreblock.gui.rendering.camera.view.person.FirstPersonView
import org.libreblock.gui.rendering.camera.view.person.ThirdPersonView
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.shader.pack.PackBackendFake
import org.libreblock.gui.rendering.shader.pack.PackBackendFake.Companion.packFrame
import org.libreblock.gui.rendering.shader.pack.PackBatch
import org.libreblock.gui.rendering.shader.pack.PackShaderFamilies
import org.libreblock.gui.rendering.shader.pack.world.PackEffects
import org.libreblock.gui.rendering.system.base.settings.DefaultSettings
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureLoader
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureRenderData
import org.libreblock.physics.ItemUsing
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.reflect.full.primaryConstructor

@Test(groups = ["block_entity_rendering"])
class BeamDrawerTest {
    private val spyglass = object : Item(minecraft("spyglass")) {}

    fun `beam radius scale is 1 while scoping with a spyglass, also in third person`() {
        val context = EntityRendererTestUtil.createContext()
        try {
            val player = context.requireSession().player
            val camera = Vec3d(0.5, 64.0, 192.5)
            (context.camera.view.view as FirstPersonView).eyePosition = camera
            val beacon = BlockPosition(0, 64, 0)
            assertEquals(BeamDrawer.radiusScale(context, beacon), 2.0f)

            val stack = ItemStack(spyglass)
            player.items.inventory[Hands.MAIN] = stack
            player.using = ItemUsing(Hands.MAIN, stack, 1200)
            assertEquals(BeamDrawer.radiusScale(context, beacon), 1.0f)

            @Suppress("UNCHECKED_CAST")
            val view = ViewManager::class.java.getDeclaredField("view\$delegate").apply { isAccessible = true }.get(context.camera.view) as DataObserver<CameraView>
            view.set(ThirdPersonView(context.camera, true).apply { eyePosition = camera })
            assertTrue(context.camera.view.view is ThirdPersonView)
            assertFalse(BlockEntityRenderSystem.of(context).scoping)
            assertTrue(BlockEntityRenderSystem.of(context).usingSpyglass)
            assertEquals(BeamDrawer.radiusScale(context, beacon), 1.0f)

            player.using = null
            assertEquals(BeamDrawer.radiusScale(context, beacon), 2.0f)
        } finally {
            BlockEntityRenderSystem.unload(context)
        }
    }

    fun `only the solid beam draws before the translucent draws`() {
        val context = EntityRendererTestUtil.createContext()
        try {
            context::thread.forceSet(Thread.currentThread())
            context.textures.static.create(BeamDrawer.BEACON).apply {
                this::loader.forceSet(DummyTextureLoader); load(context); renderData = DummyTextureRenderData; state = TextureStates.LOADED
            }
            val render = context.system as DummyRenderSystem
            val draws = ArrayList<RenderSettings>()
            val buffers = ArrayList<DummyVertexBuffer>()
            render.onDraw = { draws += render.settings; buffers += it as DummyVertexBuffer }
            val system = BlockEntityRenderSystem.of(context)
            BeamDrawer.draw(system, BlockPosition(0, 64, 0), BeamDrawer.BEACON, 0.0f, 2048.0f, 1.0f, 0.2f, 0.25f, -1, 0.0f)
            assertEquals(draws.map { it.blending }, listOf(false))
            assertTrue(draws.single().depthMask)
            assertTrue(draws.single().faceCulling)
            assertEquals(listOf("position", "color", "uv"), BeamDrawer.BeamMeshStruct::class.primaryConstructor!!.parameters.map { it.name })
            assertEquals(BeamDrawer.BeamMeshStruct, buffers.single().struct)
            val data = buffers.single().data
            for (vertex in 0 until data.size / BeamDrawer.BeamMeshStruct.floats) assertEquals(data[vertex * BeamDrawer.BeamMeshStruct.floats + 3].toRawBits(), -1)

            draws.clear()
            buffers.clear()
            for (draw in system.glows) draw()
            assertEquals(draws, listOf(DefaultSettings.TRANSLUCENT.copy(depthMask = false)))
        } finally {
            BlockEntityRenderSystem.unload(context)
        }
    }

    /** The centers (x, z) of the sides whose front, counter-clockwise, faces [camera]. */
    private fun DummyVertexBuffer.visible(camera: Vec3d): Set<Pair<Float, Float>> {
        val floats = BeamDrawer.BeamMeshStruct.floats
        val sides = data.size / floats / 4
        val perSide = indices.size / sides
        val visible = LinkedHashSet<Pair<Float, Float>>()
        for (side in 0 until sides) {
            val (a, b, c) = List(3) { indices[side * perSide + it] * floats }.map { Vec3d(data[it].toDouble(), data[it + 1].toDouble(), data[it + 2].toDouble()) }
            val normalX = (b.y - a.y) * (c.z - a.z) - (b.z - a.z) * (c.y - a.y)
            val normalY = (b.z - a.z) * (c.x - a.x) - (b.x - a.x) * (c.z - a.z)
            val normalZ = (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x)
            if (normalX * (camera.x - a.x) + normalY * (camera.y - a.y) + normalZ * (camera.z - a.z) <= 0.0) continue
            fun center(axis: Int) = (0 until 4).map { data[(side * 4 + it) * floats + axis] }.average().let { Math.round(it * 10000.0) / 10000.0f }
            visible += Pair(center(0), center(2))
        }
        return visible
    }

    fun `solid sides face outward, glow sides inward`() {
        val context = EntityRendererTestUtil.createContext()
        try {
            context::thread.forceSet(Thread.currentThread())
            for (texture in listOf(BeamDrawer.BEACON, BeamDrawer.GATEWAY)) context.textures.static.create(texture).apply {
                this::loader.forceSet(DummyTextureLoader); load(context); renderData = DummyTextureRenderData; state = TextureStates.LOADED
            }
            val buffers = ArrayList<DummyVertexBuffer>()
            val render = context.system as DummyRenderSystem
            render.onDraw = { assertTrue(render.settings.faceCulling); buffers += it as DummyVertexBuffer }
            val system = BlockEntityRenderSystem.of(context)
            for (texture in listOf(BeamDrawer.BEACON, BeamDrawer.GATEWAY)) {
                buffers.clear()
                system.glows.clear()
                BeamDrawer.draw(system, BlockPosition(0, 0, 0), texture, 0.0f, 2048.0f, 1.0f, 0.2f, 0.25f, -1, 0.0f)
                for (draw in system.glows) draw()
                val (solid, glow) = buffers
                val outside = Vec3d(0.5, 5.0, -10.0)
                assertEquals(solid.visible(outside), setOf(Pair(0.5f, 0.3586f)))
                assertEquals(glow.visible(outside), setOf(Pair(0.5f, 0.75f), Pair(0.25f, 0.5f), Pair(0.75f, 0.5f)))
                val inside = Vec3d(0.5, 5.0, 0.5)
                assertEquals(solid.visible(inside), emptySet<Pair<Float, Float>>())
                assertEquals(glow.visible(inside).size, 4)
                val between = Vec3d(0.5, 5.0, 0.3)
                assertEquals(solid.visible(between), setOf(Pair(0.5f, 0.3586f)))
                assertEquals(glow.visible(between).size, 4)
            }
        } finally {
            BlockEntityRenderSystem.unload(context)
        }
    }

    fun `beam shader reads block vertex color`() {
        val vertex = BeamDrawerTest::class.java.getResourceAsStream("/assets/libreblock/rendering/shader/block_entities/beam/beam.vsh")!!.use { it.readAllBytes().decodeToString() }
        assertTrue("layout (location = 1) in float vinColor;" in vertex && "layout (location = 2) in vec2 vinUV;" in vertex)
        assertTrue("getRGBAColor(floatBitsToUint(vinColor))" in vertex)
    }

    fun `a beam drawn by the client's own shader leaves its vertices behind in the world batch`() {
        val context = EntityRendererTestUtil.createContext()
        try {
            context.textures.static.create(BeamDrawer.BEACON).apply {
                this::loader.forceSet(DummyTextureLoader); load(context); renderData = DummyTextureRenderData; state = TextureStates.LOADED
            }
            val backend = PackBackendFake().apply { batch = PackBatch.HAND }
            context.packEffects = PackEffects(backend, context.packFrame(backend)) { null }
            val system = BlockEntityRenderSystem.of(context)
            BeamDrawer.draw(system, BlockPosition(0, 64, 0), BeamDrawer.BEACON, 0.0f, 2048.0f, 1.0f, 0.2f, 0.25f, -1, 0.0f)
            for (draw in system.glows) draw()
            val expected = Triple(PackBatch.WORLD, 16, PackShaderFamilies.BLOCK.stride)
            assertEquals(backend.skipped, listOf(expected, expected))
        } finally {
            context.packEffects = null
            BlockEntityRenderSystem.unload(context)
        }
    }

    fun `beam radius scale measures from the camera, not the camera entity`() {
        val context = EntityRendererTestUtil.createContext()
        try {
            context.requireSession().camera.entity.renderInfo::position.forceSet(Vec3d(0.5, 64.0, 0.5)._0)
            @Suppress("UNCHECKED_CAST")
            val view = ViewManager::class.java.getDeclaredField("view\$delegate").apply { isAccessible = true }.get(context.camera.view) as DataObserver<CameraView>
            view.set(ThirdPersonView(context.camera, true).apply { eyePosition = Vec3d(0.5, 70.0, 288.5) })
            assertEquals(BeamDrawer.radiusScale(context, BlockPosition(0, 64, 0)), 3.0f)
        } finally {
            BlockEntityRenderSystem.unload(context)
        }
    }
}
