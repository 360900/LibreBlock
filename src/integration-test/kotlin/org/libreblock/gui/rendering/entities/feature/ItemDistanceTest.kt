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

package org.libreblock.gui.rendering.entities.feature

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.time.TimeUtil.now
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.decoration.ItemFrame
import org.libreblock.data.entities.entities.item.ItemEntity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.camera.view.person.FirstPersonView
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.feature.mesh.MeshedFeature
import org.libreblock.gui.rendering.entities.renderer.decoration.ItemFrameRenderer
import org.libreblock.gui.rendering.entities.renderer.item.ItemEntityRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.gui.rendering.textures.TextureTestUtil.prepare
import org.libreblock.gui.rendering.textures.TextureTestUtil.upload
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.MeshStates
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertSame
import org.testng.annotations.Test

@Test(groups = ["rendering"])
class ItemDistanceTest {
    private fun entities(): EntitiesRenderer {
        val entities = EntityRendererTestUtil.create()
        val session = entities.session
        val context = entities.context
        context.prepare(mapOf(
            minecraft("textures/item/apple.png") to png(16, 16, 0xFFFFFFFF.toInt()),
            minecraft("models/item/apple.json") to """{"parent":"builtin/generated","textures":{"layer0":"minecraft:item/apple"}}""".toByteArray(),
            minecraft("items/apple.json") to """{"model":{"type":"minecraft:model","model":"minecraft:item/apple"}}""".toByteArray(),
        ), mutableMapOf())
        val models = context.models.item.models
        models.load(context.requireSession().assets, session.registries)
        context.upload()
        models.bake()
        return entities
    }

    private fun renderer(entities: EntitiesRenderer = entities()): ItemEntityRenderer {
        val session = entities.session
        val context = entities.context
        val item = ItemEntity(session, session.registries.entityType[minecraft("item")]!!, EntityData(session), Vec3d(60.0, 64.0, 0.0), EntityRotation.EMPTY).apply {
            init()
            data[ItemEntity.ITEM_DATA] = ItemStack(session.registries.item[minecraft("apple")]!!)
        }
        val renderer = ItemEntityRenderer(entities, item)
        renderer.item.stack = item.stack
        (context.camera.view.view as FirstPersonView).eyePosition = Vec3d(0.0, 64.0, 0.0)
        renderer.updateVisibility(EntityVisibilityLevels.VISIBLE)
        renderer.update(now())
        return renderer
    }

    private val ItemEntityRenderer.mesh get() = MeshedFeature::class.java.getDeclaredField("mesh").apply { isAccessible = true }.get(item)

    fun `item models are built beyond 48 blocks`() {
        assertNotNull(renderer().mesh)
    }

    /** Every entity had its own mesh once; a reload has to let go of the shared one, as its texture places are outdated. */
    fun `equal stacks share one upload, made again after a reload`() {
        val entities = entities()
        var uploads = 0
        (entities.context.system as DummyRenderSystem).onUpload = { uploads++ }
        val renderers = List(20) { renderer(entities) }
        fun frame() = renderers.map { renderer ->
            renderer.update(now())
            renderer.enqueueUnload()
            renderer.item.prepare()
            renderer.mesh
        }
        val first = frame()
        assertEquals(uploads, 1)
        frame()
        assertEquals(uploads, 1)
        entities.meshes.forget()
        renderers.forEach { it.invalidate(); it.enqueueUnload() }
        val second = frame()
        assertEquals(uploads, 2)
        for ((old, new) in first.zip(second)) assertNotSame(new, old)
        entities.queue.work()
        for (old in first) assertEquals((old as Mesh).state, MeshStates.UNLOADED)
        assertEquals(entities.meshes.size, 1)
    }

    fun `item frames build their item again after a reload`() {
        val entities = entities()
        val session = entities.session
        val frame = ItemFrame(session, session.registries.entityType[ItemFrame.identifier]!!, EntityData(session), Vec3d(5.0, 64.0, 0.0), EntityRotation.EMPTY).apply {
            init()
            data[ItemFrame::class.java.getDeclaredField("ITEM_DATA").apply { isAccessible = true }.get(null) as EntityDataField] = ItemStack(session.registries.item[minecraft("apple")]!!)
        }
        val renderer = ItemFrameRenderer(entities, frame)
        val feature = ItemFrameRenderer::class.java.getDeclaredField("frameFeature").apply { isAccessible = true }.get(renderer)
        fun mesh(): Mesh? {
            renderer.updateVisibility(EntityVisibilityLevels.VISIBLE)
            renderer.update(now())
            return feature::class.java.getDeclaredField("itemMesh").apply { isAccessible = true }.get(feature) as Mesh?
        }
        val first = mesh()
        assertNotNull(first)
        assertSame(mesh(), first)
        entities.meshes.forget()
        renderer.invalidate()
        val second = mesh()
        assertNotNull(second)
        assertNotSame(second!!.buffer, first!!.buffer)
        entities.queue.work()
        assertEquals(first.state, MeshStates.UNLOADED)
        assertSame(mesh(), second)
    }

    fun `a changed stack is built in the same frame`() {
        val renderer = renderer()
        val previous = renderer.mesh
        renderer.item.stack = ItemStack(renderer.item.stack!!.item, 20)
        renderer.update(now())
        renderer.enqueueUnload()
        assertNotNull(renderer.mesh)
        assertNotSame(renderer.mesh, previous)
    }
}
