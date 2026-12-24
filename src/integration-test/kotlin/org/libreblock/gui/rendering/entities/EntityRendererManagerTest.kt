/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.entities

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.reflection.ReflectionUtil.field
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.reflection.ReflectionUtil.getFieldOrNull
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.createEntity
import org.libreblock.gui.rendering.entities.factory.DefaultEntityModels
import org.libreblock.gui.rendering.entities.factory.RegisteredEntityModelFactory
import org.libreblock.gui.rendering.entities.renderer.DummyEntityRenderer
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels
import org.libreblock.gui.rendering.entities.visibility.VisibilityManager
import org.libreblock.gui.rendering.renderer.renderer.RendererManager
import org.libreblock.test.ITUtil.allocate
import org.libreblock.util.KUtil.startInit
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds

@Test(groups = ["entity_renderer", "rendering"])
class EntityRendererManagerTest {


    private fun create(): EntityRendererManager {
        val renderer = EntityRendererTestUtil.create()
        return EntityRendererManager(renderer)
    }

    fun setup() {
        val renderer = create()
        renderer.init()
    }

    fun `spawn single entity`() {
        val renderer = create()
        renderer.init()
        val entity = renderer.renderer.createEntity(Pig)
        assertEquals(renderer.size, 0)
        renderer.renderer.session.world.entities.add(1, null, entity)
        renderer.renderer.queue.work()
        assertEquals(renderer.size, 1)
        renderer.renderer.session.world.entities.remove(1)
        renderer.renderer.queue.work()
        assertEquals(renderer.size, 0)
    }

    fun `spawn multiple entities`() {
        val renderer = create()
        renderer.init()
        val e1 = renderer.renderer.createEntity(Pig)
        val e2 = renderer.renderer.createEntity(Pig)
        val e3 = renderer.renderer.createEntity(Pig)
        assertEquals(renderer.size, 0)
        renderer.renderer.session.world.entities.add(1, null, e1)
        renderer.renderer.session.world.entities.add(2, null, e2)
        renderer.renderer.queue.work()
        assertEquals(renderer.size, 2)
        renderer.renderer.session.world.entities.add(3, null, e3)
        renderer.renderer.queue.work()
        assertEquals(renderer.size, 3)
        renderer.renderer.session.world.entities.remove(1)
        renderer.renderer.queue.work()
        assertEquals(renderer.size, 2)
        renderer.renderer.session.world.entities.remove(2)
        renderer.renderer.session.world.entities.remove(3)
        renderer.renderer.queue.work()
        assertEquals(renderer.size, 0)
    }

    /** The build, the init and the post init are separate steps of a join, which can be undone after any of them */
    fun `a renderer unloads after each step of a join`() {
        for (step in 0..3) for (factory in listOf(Pig, RemotePlayerEntity)) {
            val renderer = EntityRendererTestUtil.create()
            renderer::visibility.forceSet(VisibilityManager(renderer))
            renderer::drawer.forceSet(EntityDrawer(renderer))
            renderer::pickups.forceSet(PickupAnimations(renderer))
            if (step >= 1) {
                val entity = renderer.create(factory)
                entity.entity.draw()
                if (step >= 2) entity.hitbox.update(0.0.seconds)
                if (step >= 3) entity.hitbox.prepare()
            }
            renderer.unload()
            assertEquals(renderer.renderers.size, 0, "step $step")
        }
    }

    fun `parallel entity update collects visible entities in insertion order`() {
        val renderer = EntityRendererTestUtil.create()
        val manager = RendererManager::class.java.allocate()
        RendererManager::class.java.getFieldOrNull("renderers")!!.field[manager] = LinkedHashMap<Any, Any>()
        renderer.context::renderer.forceSet(manager)
        renderer::visibility.forceSet(VisibilityManager(renderer))
        renderer::drawer.forceSet(EntityDrawer(renderer))
        renderer::pickups.forceSet(PickupAnimations(renderer))
        val collected = mutableListOf<Int>()
        val countsAtCollection = mutableListOf<Int>()
        val visibilityChecks = AtomicInteger()
        val entityCount = 64
        var hiddenRemainder = 0
        var next = 0
        val factory = object : RegisteredEntityModelFactory<Pig> {
            override val identifier = Pig.identifier
            override fun create(renderer: EntitiesRenderer, entity: Pig): EntityRenderer<Pig> {
                val label = next++
                return object : EntityRenderer<Pig>(renderer, entity) {
                    override fun updateVisibility(level: EntityVisibilityLevels) {
                        super.updateVisibility(EntityVisibilityLevels.VISIBLE)
                        visibilityChecks.incrementAndGet()
                    }

                    override fun isVisible() = label % 3 != hiddenRemainder

                    override fun collect(drawer: EntityDrawer) {
                        collected += label
                        countsAtCollection += visibilityChecks.get()
                    }
                }
            }
        }
        val type = EntityRendererTestUtil.PIG.copy(modelFactory = factory)
        repeat(entityCount) { index ->
            val entity = Pig.build(renderer.session, type, EntityData(renderer.session), Vec3d(1.0, 1.0, 1.0), EntityRotation.EMPTY, UUID(1L, index.toLong()))!!
            entity.startInit()
            renderer.renderers.add(entity)
        }
        for (hidden in 0..1) {
            hiddenRemainder = hidden
            collected.clear()
            countsAtCollection.clear()
            visibilityChecks.set(0)
            renderer.prepareDrawAsync()
            val expected = (0 until entityCount).filter { it % 3 != hidden }
            assertEquals(collected, expected)
            assertEquals(countsAtCollection, List(expected.size) { entityCount })
            assertEquals(renderer.rendered, expected.size)
        }
    }

    fun `entities iterate in insertion order and post-init replacement keeps their place`() {
        val renderer = create()
        renderer.init()
        val entities = (1..32).map { renderer.renderer.createEntity(Pig).also { it.type.modelFactory = null } }
        entities.forEachIndexed { index, entity -> renderer.renderer.session.world.entities.add(index + 1, null, entity) }
        renderer.renderer.queue.work()
        assertEquals(renderer.size, entities.size)
        entities.forEach { assertTrue(it.renderer is DummyEntityRenderer) }
        val model = DefaultEntityModels[Pig.identifier]
        assertNotNull(model)
        entities.filterIndexed { index, _ -> index % 2 == 0 }.forEach { it.type.modelFactory = model }
        renderer.postInit()
        entities.forEachIndexed { index, entity -> assertEquals(entity.renderer is DummyEntityRenderer, index % 2 != 0) }
        val visited = mutableListOf<Entity>()
        renderer.iterate(update = { true }) { visited += it.entity }
        assertEquals(visited, entities)
    }
}
