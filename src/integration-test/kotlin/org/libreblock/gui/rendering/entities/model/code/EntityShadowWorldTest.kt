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

package org.libreblock.gui.rendering.entities.model.code

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.block.container.storage.ShulkerBoxBlockEntity
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.entities.entities.item.FallingBlockEntity
import org.libreblock.data.entities.entities.monster.Shulker
import org.libreblock.data.physics.spec.MovementSpecUtil.set
import org.libreblock.data.physics.spec.MovementSpecUtil.state
import org.libreblock.data.physics.spec.MovementSpecUtil.world
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.text.TextComponent
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.camera.view.person.FirstPersonView
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.renderer.EntityDisplay
import org.libreblock.gui.rendering.entities.renderer.item.FallingBlockEntityRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.time.TimeSource.Monotonic

/** rendering/entity-light-shadows B3 and B5 against real block states. */
@Test(groups = ["entities"])
class EntityShadowWorldTest {

    /** Ends the frame's collection: submits the batch and starts the next one. */
    private fun EntitiesRenderer.commitShadows(drawer: EntityDrawer) {
        features.shadow.commit(drawer)
        features.shadow.update()
    }

    private fun floor(block: String?): AABB? {
        val session = world(null)
        session[0, 63, 0] = block?.let { session.state(it) }
        return EntityShadowPieces.floor(session.world, BlockPosition(0, 63, 0))
    }

    fun `full cubes take pieces on their top face`() {
        assertEquals(floor("stone"), AABB.BLOCK)
        assertEquals(floor("glass"), AABB.BLOCK)
        assertEquals(floor("oak_leaves"), AABB.BLOCK)
    }

    fun `invisible render shapes take no piece`() {
        assertNull(floor("barrier"))
        assertNull(floor(null))
        assertNull(floor("water"))
    }

    fun `blocks without the full flag take no piece`() {
        assertNull(floor("soul_sand"))
        assertNull(floor("mud"))
        assertNull(floor("farmland"))
        assertNull(floor("oak_slab"))
    }

    fun `shulker box takes a piece while its lid is at 0`() {
        val session = world(null)
        val position = BlockPosition(0, 63, 0)
        session[0, 63, 0] = session.state("shulker_box")
        val entity = session.world.getBlockEntityOrNull(position) as ShulkerBoxBlockEntity
        assertEquals(EntityShadowPieces.floor(session.world, position), AABB.BLOCK)
        entity.setBlockActionData(1, 1)
        entity.tick()
        assertNull(EntityShadowPieces.floor(session.world, position))
        repeat(10) { entity.tick() }
        assertEquals(entity.status, ShulkerBoxBlockEntity.Status.OPENED)
        entity.setBlockActionData(1, 0)
        entity.tick()
        while (entity.status != ShulkerBoxBlockEntity.Status.CLOSED) {
            assertNull(EntityShadowPieces.floor(session.world, position))
            entity.tick()
        }
        assertEquals(EntityShadowPieces.floor(session.world, position), AABB.BLOCK)
    }

    fun `shulker box without its block entity takes a piece`() {
        val session = world(null)
        val position = BlockPosition(0, 63, 0)
        session[0, 63, 0] = session.state("shulker_box")
        assertNotNull(session.world.getBlockEntityOrNull(position))
        session.world.chunks[position.chunkPosition]!![position.sectionHeight]!!.entities[position.inSectionPosition] = null
        assertNull(session.world.getBlockEntityOrNull(position))
        assertEquals(EntityShadowPieces.floor(session.world, position), AABB.BLOCK)
    }

    fun `missing chunk takes no piece`() {
        val session = world(null)
        assertNull(EntityShadowPieces.floor(session.world, BlockPosition(100000, 63, 100000)))
    }

    fun `cell light outside the world limit`() {
        val session = world(null)
        assertEquals(EntityShadowPieces.light(session.world, BlockPosition(30000000, 64, 0)), 15)
    }

    fun `falling block without a model still has its shadow`() {
        val session = createSession(2, light = true)
        session[1, 63, 1] = session.state("stone")
        val entities = EntityRendererTestUtil.create(session)
        (entities.context.camera.view.view as FirstPersonView).eyePosition = Vec3d(1.5, 65.5, 4.5)
        val renderer = entities.create(FallingBlockEntity) as FallingBlockEntityRenderer
        renderer.hitbox.enabled = false
        val entity = renderer.entity
        entity.forceTeleport(Vec3d(1.5, 64.4, 1.5))
        entity.renderInfo.reset()
        entity.setObjectData(session.registries.blockState.getId(session.state("barrier")))
        entity.data[Entity.CUSTOM_NAME_DATA] = TextComponent("Falling barrier")
        entity.data[Entity.CUSTOM_NAME_VISIBLE_DATA] = true
        entity.burningTime = 100
        entity.attachment.attached = entities.create(Pig).entity
        renderer.updateVisibility(EntityVisibilityLevels.VISIBLE)
        renderer.update(Monotonic.markNow())
        assertTrue(entity.showsFire)
        assertFalse(EntityLight.flame(entity))
        assertFalse(renderer.showsName)
        assertEquals(renderer.shadowRadius, 0.5f)
        assertNull(renderer.block.state)
        assertTrue(EntityShadowPieces.light(session.world, BlockPosition(1, 64, 1)) > 3)
        val drawer = EntityDrawer(entities)
        renderer.collect(drawer)
        entities.commitShadows(drawer)
        drawer.prepare()
        assertEquals(drawer.size, 1)

        drawer.clear()
        session[1, 64, 1] = session.state("barrier")
        renderer.update(Monotonic.markNow())
        renderer.collect(drawer)
        entities.commitShadows(drawer)
        drawer.prepare()
        assertEquals(drawer.size, 0)
    }

    fun `falling block equal to the block at its position has no shadow`() {
        val session = createSession(1)
        val renderer = EntityRendererTestUtil.create(session).create(FallingBlockEntity) as FallingBlockEntityRenderer
        renderer.entity.setObjectData(session.registries.blockState.getId(session.state("sand")!!))
        assertEquals(renderer.shadowRadius, 0.5f)
        session[1, 1, 1] = session.state("sand")
        assertEquals(renderer.shadowRadius, 0.0f)
        session[1, 1, 1] = session.state("stone")
        assertEquals(renderer.shadowRadius, 0.5f)
    }

    fun `the update computes shadow and ropes before the collection`() {
        val session = createSession(2, light = true)
        session[0, 63, 0] = session.state("stone")
        val entities = EntityRendererTestUtil.create(session)
        (entities.context.camera.view.view as FirstPersonView).eyePosition = Vec3d(0.5, 64.0, 4.5)
        val renderer = entities.create(Pig)
        renderer.entity.forceTeleport(Vec3d(0.5, 64.0, 0.5))
        renderer.entity.renderInfo.reset()
        renderer.entity.attachment.attached = entities.create(Pig).entity
        renderer.updateVisibility(EntityVisibilityLevels.VISIBLE)
        renderer.update(kotlin.time.TimeSource.Monotonic.markNow())
        assertEquals(renderer.leash.ropes.size, 1)
        session[0, 63, 0] = null
        val drawer = EntityDrawer(entities).also { renderer.shadow.collect(it); entities.commitShadows(it) }.apply { prepare() }
        assertEquals(drawer.size, 1)
    }

    fun `spawner mob shadow uses the display entity's own position for extraction`() {
        val session = createSession(2, light = true)
        session[0, 63, 0] = session.state("stone")
        val entities = EntityRendererTestUtil.create(session)
        val view = entities.context.camera.view.view as FirstPersonView
        val renderer = entities.create(Pig)
        val anchor = Vec3d(20.5, 64.4, 0.5)
        renderer.entity.forceTeleport(anchor)
        renderer.entity.renderInfo.reset()
        renderer.display = EntityDisplay().apply {
            position = Vec3d(0.5, 64.0, 0.5)
            draw(BlockEntityRenderLogic.spawnerTransform(0.0f, 1.0f, 1.0f))
        }
        val drawer = EntityDrawer(entities)
        view.eyePosition = Vec3d(0.5, 64.0, 4.5)
        renderer.shadow.compute()
        renderer.shadow.collect(drawer)
        entities.commitShadows(drawer)
        drawer.prepare()
        assertEquals(drawer.size, 1)
        drawer.clear()
        view.eyePosition = anchor
        renderer.shadow.compute()
        renderer.shadow.collect(drawer)
        entities.commitShadows(drawer)
        drawer.prepare()
        assertEquals(drawer.size, 0)
    }

    fun `all shadows of a frame are one mesh that stays while nothing changes`() {
        val session = createSession(2, light = true)
        session[0, 63, 0] = session.state("stone")
        val entities = EntityRendererTestUtil.create(session)
        (entities.context.camera.view.view as FirstPersonView).eyePosition = Vec3d(0.5, 64.0, 4.5)
        val renderers = List(3) { index ->
            entities.create(Pig).also { it.entity.forceTeleport(Vec3d(0.3 + index * 0.2, 64.0, 0.5)); it.entity.renderInfo.reset() }
        }
        val drawer = EntityDrawer(entities)
        val register = entities.features.shadow
        var uploads = 0
        (entities.context.system as DummyRenderSystem).onUpload = { uploads++ }
        fun frame(): Mesh {
            drawer.clear()
            register.update()
            for (renderer in renderers) { renderer.shadow.compute(); renderer.shadow.collect(drawer) }
            register.commit(drawer)
            drawer.prepare()
            assertEquals(drawer.size, 1)
            return register.javaClass.getDeclaredField("mesh").apply { isAccessible = true }.get(register) as Mesh
        }
        val first = frame()
        assertEquals(uploads, 1)
        val data = (first.buffer as DummyVertexBuffer).data
        assertEquals(data.toList(), renderers.flatMap { it.shadow.vertices.toList() })
        assertSame(frame(), first)
        assertEquals(uploads, 1)
        renderers[1].entity.forceTeleport(Vec3d(0.6, 64.0, 0.6))
        renderers[1].entity.renderInfo.reset()
        val moved = frame()
        assertNotSame(moved, first)
        (entities.context.camera.view.view as FirstPersonView).eyePosition = Vec3d(0.5, 64.0, 9.5) // only fades them
        assertNotSame(frame(), moved)
    }

    fun `shulker and item frame have no shadow`() {
        val session = world(null)
        val shulker = session.registries.entityType[Shulker.identifier]!!.build(session, Vec3d(0.5, 64.0, 0.5), EntityRotation.EMPTY, null, null)!!.apply { init() }
        assertEquals(EntityShadows.radius(shulker), 0.0f)
        assertNull(EntityShadows.FINAL[minecraft("item_frame")])
    }
}
