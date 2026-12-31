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

package org.libreblock.data.registries.blocks.shapes

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.animal.Fox
import org.libreblock.data.entities.entities.animal.Strider
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.data.registries.blocks.BlockStateTestUtil.state
import org.libreblock.data.registries.blocks.handler.entity.EntityCollisionHandler
import org.libreblock.data.registries.blocks.shapes.collision.context.EntityCollisionContext
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.properties.shape.collision.CollidableBlock
import org.libreblock.data.registries.blocks.types.properties.shape.outline.OutlinedBlock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.collision.CollisionShape
import org.libreblock.data.world.iterator.WorldIterator
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.physics.parts.InsideBlocksPhysics.applyInsideBlocks
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.test.testEntryGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

/** block/shapes: contexts, visual ray tests and the powder snow entity-inside shape. */
@Test(groups = ["block"])
class ShapeContextIT {
    private val position = BlockPosition(0, 64, 0)

    private fun player(): LocalPlayerEntity {
        val session = createSession(1)
        session.registries.parent = CreativeTestUtil.vanilla
        return createPlayer(session)
    }

    private fun s(name: String, vararg properties: Pair<String, String>) = CreativeTestUtil.vanilla.state(name, *properties)

    private fun LivingEntity.hold(item: String) {
        equipment[EquipmentSlots.MAIN_HAND] = ItemStack(CreativeTestUtil.vanilla.item[minecraft(item)]!!)
    }

    private fun LocalPlayerEntity.spectate(): LivingEntity {
        val type = session.registries.entityType[minecraft("zombie")]!!
        val zombie = type.build(session, Vec3d(3.5, 64.0, 0.5), EntityRotation.EMPTY, null, UUID.randomUUID())!! as LivingEntity
        zombie.init()
        testEntryGamemode(Gamemodes.SPECTATOR)
        session.camera.entity = zombie
        return zombie
    }

    fun `camera ray passes through blocks without a visual shape`() {
        val session = player().session
        for ((y, name) in listOf(69 to "glass", 68 to "glass_pane", 67 to "short_grass", 66 to "powder_snow", 65 to "dandelion")) session.world[BlockPosition(0, y, 0)] = s(name)
        session.world[position] = s("stone")
        val hit = session.camera.target.visualRay(Vec3d(0.5, 70.5, 0.5), Vec3d(0.0, -1.0, 0.0), 10.0)!!
        assertEquals(hit.blockPosition, position)
        assertEquals(hit.distance, 5.5, 1.0E-9)
    }

    fun `camera ray stops at a visual shape`() {
        val session = player().session
        session.world[BlockPosition(0, 66, 0)] = s("snow")
        val hit = session.camera.target.visualRay(Vec3d(0.5, 70.5, 0.5), Vec3d(0.0, -1.0, 0.0), 10.0)!!
        assertEquals(hit.blockPosition, BlockPosition(0, 66, 0))
        assertEquals(hit.distance, 4.5 - 2.0 / 16.0, 1.0E-9)
    }

    fun `entity bottom is the entity's y, not the query box`() {
        val player = player()
        player.forceTeleport(Vec3d(0.5, 64.125, 0.5))
        player.input = PlayerMovementInput(sneak = true)
        val aabb = player.physics.aabb!!
        val context = EntityCollisionContext(player, aabb = AABB(aabb.min - Vec3d(0.0, 0.6, 0.0), aabb.max))
        assertEquals(context.entityBottom, 64.125)
        assertEquals(ShapeContext.of(context).entityBottom, 64.125)
        val state = s("scaffolding", "distance" to "1", "bottom" to "true")
        assertNotNull((state.block as CollidableBlock).getCollisionShape(player.session, context, position, state))
    }

    private fun Entity.set(name: String, value: Byte) {
        val index = CreativeTestUtil.vanilla.entityDataIndexMap.entries.first { name in it.key.names }.value
        data.set(index, value)
    }

    fun `a crouching fox is not sneaking for collision`() {
        val session = player().session
        val fox = session.registries.entityType[minecraft("fox")]!!.build(session, Vec3d(0.5, 65.0, 0.5), EntityRotation.EMPTY, null, UUID.randomUUID())!! as Fox
        fox.init()
        val state = s("scaffolding", "distance" to "1", "bottom" to "true")
        val block = state.block as CollidableBlock
        val standing = block.getCollisionShape(session, EntityCollisionContext.of(fox)!!, position, state)
        fox.set("FOX_FLAGS", 0x04)
        val crouching = EntityCollisionContext.of(fox)!!
        assertTrue(!crouching.descending)
        assertEquals(block.getCollisionShape(session, crouching, position, state), standing)
        fox.set("ENTITY_FLAGS", 0x02)
        assertTrue(EntityCollisionContext.of(fox)!!.descending)
    }

    fun `cursor outline uses the camera entity's held item`() {
        val player = player()
        player.hold("scaffolding")
        val zombie = player.spectate()
        zombie.hold("light")
        val light = s("light")
        assertNotNull((light.block as OutlinedBlock).getOutlineShape(player.session, position, light))
        val scaffolding = s("scaffolding", "bottom" to "false")
        val shape = (scaffolding.block as OutlinedBlock).getOutlineShape(player.session, position, scaffolding)
        assertTrue(shape != null && shape != AABB.BLOCK)
    }

    fun `cursor outline ignores the own held item while spectating`() {
        val player = player()
        player.hold("light")
        player.spectate()
        val light = s("light")
        assertNull((light.block as OutlinedBlock).getOutlineShape(player.session, position, light))
    }

    private fun insideSnow(fallDistance: Float): LocalPlayerEntity {
        val player = player()
        player.session.world[position] = s("powder_snow")
        player.forceTeleport(Vec3d(0.5, 64.9, 0.5))
        player.burningTime = 100
        val physics = player.physics
        physics.fallDistance = fallDistance
        physics.moves.clear()
        physics.moves += Vec3d(0.5, 64.9, 0.5) to Vec3d(0.5, 64.9, 0.5)
        physics.applyInsideBlocks()
        return player
    }

    fun `falling entity on the powder snow surface is not inside`() {
        val player = insideSnow(3.0f)
        assertEquals(player.burningTime, 100)
        assertTrue(!player.physics.inPowderSnow)
    }

    fun `entity without a powder snow collision is inside the full block`() {
        assertEquals(insideSnow(0.0f).burningTime, 0)
    }

    fun `anvils collide as full blocks before 1_9 and keep their shape after`() {
        val session = player().session
        val network = session.connection as TestNetwork
        network.serverProtocol = 47
        for (name in listOf("anvil", "chipped_anvil", "damaged_anvil")) {
            for (facing in listOf("north", "east", "south", "west")) {
                val state = s(name, "facing" to facing)
                assertEquals(WorldIterator(AABB.BLOCK + position, session.world).getCollisionShape(position, state, null), AABB.BLOCK, "$name $facing")
            }
        }
        for (protocol in listOf(107, ProtocolDefinition.PROTOCOL_VERSION)) {
            network.serverProtocol = protocol
            val state = s("anvil", "facing" to "north")
            val shape = WorldIterator(AABB.BLOCK + position, session.world).getCollisionShape(position, state, null)
            assertNotNull(shape)
            assertTrue(shape != AABB.BLOCK, "protocol $protocol")
        }
    }

    fun `central collision resolution uses position offsets and context`() {
        val session = player().session
        val bamboo = s("bamboo", "leaves" to "large")
        session.world[position] = bamboo
        val shape = WorldIterator(AABB.BLOCK + position, session.world).getCollisionShape(position, bamboo, null) as AABB
        assertEquals(shape.min.x, 2.5 / 16.0)
        assertEquals(shape.max.x, 5.5 / 16.0)
        assertEquals(shape.min.z, 2.5 / 16.0)
        assertEquals(shape.max.z, 5.5 / 16.0)
        val scaffolding = s("scaffolding", "distance" to "1", "bottom" to "true")
        val above = position + Directions.UP
        session.world[above] = scaffolding
        assertNotNull(WorldIterator(AABB.BLOCK + above, session.world).getCollisionShape(above, scaffolding, null))
    }

    fun `strider sneaking still walks on lava`() {
        val session = player().session
        val strider = session.registries.entityType[minecraft("strider")]!!.build(session, Vec3d(0.5, 64.6, 0.5), EntityRotation.EMPTY, null, UUID.randomUUID())!! as Strider
        strider.init()
        strider.set("ENTITY_FLAGS", 0x02)
        assertTrue(strider.isSneaking)
        session.world[BlockPosition(0, 64, 0)] = s("lava")
        val aabb = AABB(Vec3d(0.2, 64.6, 0.2), Vec3d(0.8, 65.6, 0.8))
        val collisions = CollisionShape(session.world, EntityCollisionContext(strider, strider.physics, aabb), aabb, Vec3d.EMPTY, null)
        assertTrue(collisions.intersects(AABB(Vec3d(0.2, 64.1, 0.2), Vec3d(0.4, 64.4, 0.4))))
    }

    fun `shared collision query gives a strider the lava standing shape`() {
        val session = player().session
        val strider = session.registries.entityType[minecraft("strider")]!!.build(session, Vec3d(0.5, 64.5, 0.5), EntityRotation.EMPTY, null, UUID.randomUUID())!! as Strider
        strider.init()
        val lava = s("lava")
        session.world[position] = lava
        val context = EntityCollisionContext.of(strider)!!
        fun query(state: BlockState = lava) = WorldIterator(AABB.BLOCK + position, session.world).getCollisionShape(position, state, context)
        assertEquals(query(), AABB(Vec3d(0.0, 0.0, 0.0), Vec3d(1.0, 0.5, 1.0)))
        assertNull(WorldIterator(AABB.BLOCK + position, session.world).getCollisionShape(position, lava, null))
        assertNull(query(s("water")))
        session.world[position + Directions.UP] = s("lava", "level" to "3")
        assertNull(query())
    }

    private fun LocalPlayerEntity.strider(position: Vec3d): Strider {
        val strider = session.registries.entityType[minecraft("strider")]!!.build(session, position, EntityRotation.EMPTY, null, UUID.randomUUID())!! as Strider
        strider.init()
        return strider
    }

    fun `descending strider steps from snow onto lava by its own y`() {
        val player = player()
        val session = player.session
        session.world[position] = s("snow", "layers" to "4")
        val lava = position + Directions.EAST
        session.world[lava] = s("lava")
        val strider = player.strider(Vec3d(0.5, 64.6, 0.5))
        strider.physics.move(Vec3d(0.6, -0.3, 0.0))
        assertEquals(strider.physics.position.x, 1.1, 1.0E-9)
        assertEquals(strider.physics.position.y, 64.5, 1.0E-9)
        assertTrue(strider.physics.onGround)
        assertEquals(strider.physics.supportingBlock, lava)
    }

    fun `strider camera ray hits the lava standing shape`() {
        val player = player()
        val session = player.session
        session.world[position] = s("lava")
        session.world[position + Directions.DOWN] = s("stone")
        val origin = Vec3d(0.5, 70.5, 0.5)
        val down = Vec3d(0.0, -1.0, 0.0)
        assertEquals(session.camera.target.visualRay(origin, down, 10.0)!!.blockPosition, position + Directions.DOWN)
        player.testEntryGamemode(Gamemodes.SPECTATOR)
        session.camera.entity = player.strider(Vec3d(0.5, 64.6, 0.5))
        assertEquals(session.camera.entity::class, Strider::class)
        val hit = session.camera.target.visualRay(origin, down, 10.0)!!
        assertEquals(hit.blockPosition, position)
        assertEquals(hit.position.y, 64.5, 1.0E-9)
        assertEquals(hit.distance, 6.0, 1.0E-9)
    }

    fun `bubble column checks the block above at its own position`() {
        val player = player()
        val session = player.session
        val column = s("bubble_column", "drag" to "false")
        val scaffolding = s("scaffolding", "distance" to "1", "bottom" to "true")
        session.world[position] = column
        session.world[position + Directions.UP] = scaffolding
        player.forceTeleport(Vec3d(0.5, 64.5, 0.5))
        player.physics.velocity.y = 0.0
        (column.block as EntityCollisionHandler).onEntityCollision(player, player.physics, position, column)
        assertEquals(player.physics.velocity.y, 0.1)
    }
}
