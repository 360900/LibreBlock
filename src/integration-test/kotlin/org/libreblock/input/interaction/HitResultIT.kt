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

package org.libreblock.input.interaction

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.camera.target.TargetHandler
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.camera.target.targets.MissTarget
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.entities.entities.monster.SulfurCube
import org.libreblock.data.entities.entities.projectile.Arrow
import org.libreblock.data.entities.entities.projectile.Projectile
import org.libreblock.data.entities.entities.projectile.ShulkerBullet
import org.libreblock.data.entities.entities.projectile.ThrownSnowball
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.data.entities.entities.vehicle.Minecart
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.chunk.chunk.ChunkData
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.input.interaction.InteractionManager.Keys
import org.libreblock.input.interaction.InteractionSpecUtil.clientTick
import org.libreblock.input.interaction.InteractionSpecUtil.create
import org.libreblock.input.interaction.InteractionSpecUtil.creative
import org.libreblock.input.interaction.InteractionSpecUtil.entity
import org.libreblock.input.interaction.InteractionSpecUtil.hold
import org.libreblock.input.interaction.InteractionSpecUtil.press
import org.libreblock.input.interaction.InteractionSpecUtil.spawn
import org.libreblock.input.interaction.InteractionSpecUtil.stone
import org.libreblock.protocol.network.session.play.tick.TickTimerTestUtil.withResidual
import org.libreblock.protocol.packets.c2s.play.entity.interact.AttackC2SP
import org.libreblock.protocol.packets.c2s.play.item.PickItemFromEntityC2SP
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.test.testEntryGamemode
import org.libreblock.util.KUtil.startInit
import kotlin.reflect.full.declaredMemberFunctions
import kotlin.reflect.jvm.isAccessible
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.math.sqrt

/** combat/interaction, Hit result: test vectors. */
@Test(groups = ["interaction"])
class HitResultIT {
    private val eye = 65.62000000476837

    fun `stone below at pitch 90`() {
        val player = create(pitch = 90.0f)
        player.session.world[BlockPosition(0, 63, 0)] = stone(player.session)
        player.session.camera.target.update()
        val target = player.session.camera.target.target as BlockTarget
        assertEquals(target.blockPosition, BlockPosition(0, 63, 0))
        assertEquals(target.direction, Directions.UP)
        assertEquals(target.position, Vec3d(0.5, 64.0, 0.5))
        assertFalse(target.inside)
    }

    fun `stone in front at pitch 0`() {
        val player = create()
        player.session.world[BlockPosition(0, 65, 4)] = stone(player.session)
        player.session.camera.target.update()
        val target = player.session.camera.target.target as BlockTarget
        assertEquals(target.blockPosition, BlockPosition(0, 65, 4))
        assertEquals(target.direction, Directions.NORTH)
        assertEquals(target.position, Vec3d(0.5, eye, 4.0))
    }

    fun `tick hit uses the eye at partial tick 1`() {
        val player = create()
        val session = player.session
        session.world[BlockPosition(0, 65, 5)] = stone(session)
        player.forceTeleport(Vec3d(0.5, 64.0, 0.5))
        player.physics.setOld(Vec3d(0.5, 64.0, -7.53), player.physics.rotation)
        session.camera.target.update()
        assertEquals((session.camera.target.target as BlockTarget).blockPosition, BlockPosition(0, 65, 5))
    }

    fun `attack range block filter uses the eye at partial tick 1`() {
        val player = create()
        val session = player.session
        val range = linkedMapOf("min_reach" to 2.0f, "max_reach" to 4.6f, "min_creative_reach" to 2.0f, "max_creative_reach" to 6.5f, "hitbox_margin" to 0.125f, "mob_factor" to 1.0f)
        player.items.inventory[EquipmentSlots.MAIN_HAND] = ItemStack(InteractionSpecUtil.item(session, "stick"), components = ItemComponents(mapOf(InteractionComponents.ATTACK_RANGE to range)))
        session.world[BlockPosition(0, 65, 5)] = stone(session)
        player.forceTeleport(Vec3d(0.5, 64.0, 0.5))
        player.physics.setOld(Vec3d(0.5, 64.0, -7.53), player.physics.rotation)
        session.camera.target.update()
        val target = session.camera.target.target as BlockTarget
        assertEquals(target.blockPosition, BlockPosition(0, 65, 5))
        assertEquals(target.distance, 4.5, 0.0)
    }

    fun `attack range close block filter uses the eye at partial tick 1`() {
        val player = create()
        val session = player.session
        val range = linkedMapOf("min_reach" to 5.0f, "max_reach" to 6.0f, "min_creative_reach" to 5.0f, "max_creative_reach" to 6.5f, "hitbox_margin" to 0.125f, "mob_factor" to 1.0f)
        player.items.inventory[EquipmentSlots.MAIN_HAND] = ItemStack(InteractionSpecUtil.item(session, "stick"), components = ItemComponents(mapOf(InteractionComponents.ATTACK_RANGE to range)))
        session.world[BlockPosition(0, 65, 5)] = stone(session)
        player.forceTeleport(Vec3d(0.5, 64.0, 0.5))
        player.physics.setOld(Vec3d(0.5, 64.0, -7.53), player.physics.rotation)
        session.camera.target.update()
        val target = session.camera.target.target as BlockTarget
        assertEquals(target.blockPosition, BlockPosition(0, 65, 5))
        assertEquals(target.distance, 4.5, 0.0)
    }

    fun `attack range entity target uses the eye at partial tick 1`() {
        val player = create()
        val session = player.session
        player.hold("iron_spear")
        val entity = session.entity(AABB(0.0, 65.0, 4.0, 1.0, 66.0, 4.4))
        val current = Vec3d(0.5, 64.0, 0.5)
        val old = Vec3d(0.5, 64.0, -7.53)
        player.forceTeleport(current)
        player.physics.setOld(old, player.physics.rotation)
        session.camera.target.update()
        val target = session.camera.target.result as EntityTarget
        assertSame(target.entity, entity)
        assertEquals(target.position, Vec3d(0.5, eye, 4.0))
        val interpolated = Vec3d(old.x + 1.0 * (current.x - old.x), old.y + 1.0 * (current.y - old.y) + player.eyeHeight.toDouble(), old.z + 1.0 * (current.z - old.z))
        assertEquals(target.distance, sqrt(TargetHandler.distance2(interpolated, target.position)), 0.0)
        assertEquals(target.direction, InteractionMath.approximate(target.position - interpolated))
    }

    fun `entity nearer than the block but outside the entity range is a miss`() {
        val player = create()
        player.session.world[BlockPosition(0, 65, 4)] = stone(player.session)
        player.session.entity(AABB(0.0, 65.0, 3.7, 1.0, 66.0, 3.9))
        player.session.camera.target.update()
        assertNull(player.session.camera.target.target)
        val miss = player.session.camera.target.result as MissTarget
        assertEquals(miss.position, Vec3d(0.5, eye, 3.7))
        assertEquals(miss.direction, Directions.SOUTH)
        assertEquals(miss.blockPosition, BlockPosition(0, 65, 3))
    }

    fun `creative entity range reaches the entity`() {
        val player = create()
        player.creative()
        player.session.world[BlockPosition(0, 65, 4)] = stone(player.session)
        val entity = player.session.entity(AABB(0.0, 65.0, 3.7, 1.0, 66.0, 3.9))
        player.session.camera.target.update()
        val target = player.session.camera.target.target as EntityTarget
        assertSame(target.entity, entity)
        assertEquals(target.position, Vec3d(0.5, eye, 3.7))
    }

    private fun nearerEntity(factory: EntityFactory<*>, position: Vec3d) {
        val player = create(pitch = 30.0f, floor = true)
        val session = player.session
        val entity = session.spawn(factory, position)
        assertEquals(entity.physics.aabb, entity.defaultAABB!! + position)
        session.camera.target.update()
        assertSame((session.camera.target.target as EntityTarget).entity, entity)

        player.press(Keys.PICK)
        assertEquals((player.clientTick().single() as PickItemFromEntityC2SP).entityId, 10)
        player.press(Keys.ATTACK)
        assertEquals(player.clientTick().filterIsInstance<AttackC2SP>().single().entityId, 10)
    }

    fun `pig nearer than the block is the hit`() = nearerEntity(Pig, Vec3d(0.5, 64.0, 2.5))

    fun `minecart nearer than the block is the hit`() = nearerEntity(Minecart, Vec3d(0.5, 64.0, 2.5))

    fun `iron spear attack range ray`() {
        val player = create()
        val entity = player.session.entity(AABB(0.0, 65.0, 4.0, 1.0, 66.0, 4.4))
        player.session.camera.target.update()
        assertTrue(player.session.camera.target.result is MissTarget)

        player.hold("iron_spear")
        player.session.camera.target.update()
        val target = player.session.camera.target.target as EntityTarget
        assertSame(target.entity, entity)
        assertEquals(target.position, Vec3d(0.5, eye, 4.0))
    }

    fun `frame ray uses the interpolated pose and keeps the tick hit`() {
        val player = create()
        val session = player.session
        session.world[BlockPosition(0, 65, 4)] = stone(session)
        session.world[BlockPosition(2, 65, 4)] = stone(session)
        session.camera.target.update()
        session.camera.target.update(Vec3d(2.5, eye, 0.5), EntityRotation(0.0f, 0.0f))
        assertEquals((session.camera.target.target as BlockTarget).blockPosition, BlockPosition(2, 65, 4))
        assertEquals((session.camera.target.result as BlockTarget).blockPosition, BlockPosition(0, 65, 4))
    }

    private fun drawHalfway(entity: Entity) {
        entity.age = 1
        entity.renderInfo.sync()
        entity.session.ticker.timer.withResidual(0.5f) { entity.renderInfo.draw() }
    }

    fun `tick ray uses the head yaw of another living camera entity`() {
        val player = create()
        val session = player.session
        player.forceTeleport(Vec3d(0.5, 64.0, -6.5))
        val pig = session.spawn(Pig, Vec3d(0.5, 64.0, 0.5))
        pig.physics.forceSetRotation(EntityRotation(0.0f, 0.0f))
        pig.setHeadRotation(90.0f)
        player.testEntryGamemode(Gamemodes.SPECTATOR)
        session.camera.set(pig)
        session.world[BlockPosition(-4, 64, 0)] = stone(session)
        session.world[BlockPosition(0, 64, 4)] = stone(session)
        session.camera.target.update()
        assertEquals((session.camera.target.target as BlockTarget).blockPosition, BlockPosition(-4, 64, 0))
    }

    fun `frame ray uses interpolated head yaw of another living camera entity`() {
        val player = create()
        val session = player.session
        player.forceTeleport(Vec3d(0.5, 64.0, -6.5))
        val pig = session.spawn(Pig, Vec3d(0.5, 64.0, 0.5))
        pig.physics.forceSetRotation(EntityRotation(0.0f, 0.0f))
        pig.setHeadRotation(180.0f)
        pig.oldHeadYaw = 0.0f
        player.testEntryGamemode(Gamemodes.SPECTATOR)
        session.camera.set(pig)
        session.world[BlockPosition(4, 64, 0)] = stone(session)
        session.world[BlockPosition(0, 64, 4)] = stone(session)
        session.camera.target.update()
        drawHalfway(pig)
        session.camera.target.draw()
        assertEquals((session.camera.target.target as BlockTarget).blockPosition, BlockPosition(4, 64, 0))
    }

    fun `attack range uses body yaw for a non-living camera entity`() {
        val player = create()
        val session = player.session
        player.hold("iron_spear")
        val boat = session.spawn(Boat, Vec3d(0.5, 64.0, 0.5), 11)
        assertTrue(player.attachment.mount(boat))
        boat.physics.forceSetRotation(EntityRotation(90.0f, 0.0f))
        boat.physics.forceSetHeadYaw(0.0f)
        val eye = session.camera.target.eye(boat)
        val y = eye.y.toInt()
        session.world[BlockPosition(-2, y, 0)] = stone(session)
        session.world[BlockPosition(0, y, 2)] = stone(session)
        val hit = session.camera.target.attackRange(boat, eye, 4.5)!!.result as BlockTarget
        assertEquals(hit.blockPosition, BlockPosition(-2, y, 0))
    }

    fun `frame ray starts at the camera entity's interpolated eye`() {
        val player = create()
        val session = player.session
        player.forceTeleport(Vec3d(0.5, 64.0, -6.5))
        val pig = session.spawn(Pig, Vec3d(0.5, 64.0, 0.5))
        pig.forceTeleport(Vec3d(2.5, 64.0, 0.5))
        pig.physics.setOld(Vec3d(0.5, 64.0, 0.5), pig.physics.rotation)
        player.testEntryGamemode(Gamemodes.SPECTATOR)
        session.camera.set(pig)
        for (x in 0..2) session.world[BlockPosition(x, 64, 4)] = stone(session)
        session.camera.target.update()
        drawHalfway(pig)
        assertEquals(pig.renderInfo.position, Vec3d(1.5, 64.0, 0.5))
        session.camera.target.draw()
        assertEquals((session.camera.target.target as BlockTarget).blockPosition, BlockPosition(1, 64, 4))
        assertEquals((session.camera.target.target as BlockTarget).position.y, 64.0 + pig.eyeHeight)
        assertEquals((session.camera.target.result as BlockTarget).blockPosition, BlockPosition(2, 64, 4))
    }

    fun `frame ray follows the camera entity's interpolated rotation`() {
        val player = create()
        val session = player.session
        player.forceTeleport(Vec3d(0.5, 64.0, -6.5))
        val pig = session.spawn(Pig, Vec3d(0.5, 64.0, 0.5))
        pig.physics.forceSetRotation(EntityRotation(0.0f, 90.0f))
        pig.physics.setOld(pig.physics.position, EntityRotation(0.0f, 0.0f))
        player.testEntryGamemode(Gamemodes.SPECTATOR)
        session.camera.set(pig)
        session.world[BlockPosition(0, 63, 0)] = stone(session)
        session.world[BlockPosition(0, 63, 1)] = stone(session)
        session.camera.target.update()
        drawHalfway(pig)
        assertEquals(pig.renderInfo.rotation, EntityRotation(0.0f, 45.0f))
        session.camera.target.draw()
        val frame = session.camera.target.target as BlockTarget
        assertEquals(frame.blockPosition, BlockPosition(0, 63, 1))
        assertEquals(frame.direction, Directions.UP)
        assertEquals((session.camera.target.result as BlockTarget).blockPosition, BlockPosition(0, 63, 0))
    }

    fun `frame ray of the local player uses its current rotation`() {
        val player = create()
        val session = player.session
        player.physics.setOld(player.physics.position, EntityRotation(0.0f, 90.0f))
        session.world[BlockPosition(0, 63, 0)] = stone(session)
        session.world[BlockPosition(0, 65, 4)] = stone(session)
        drawHalfway(player)
        session.camera.target.draw()
        assertEquals((session.camera.target.target as BlockTarget).blockPosition, BlockPosition(0, 65, 4))
    }

    fun `shulker bullet has the projectile pick radius`() {
        val session = create().session
        assertEquals(TargetHandler.pickRadius(session.spawn(ShulkerBullet, Vec3d(0.5, 65.0, 2.5))), 1.0)
    }

    fun `attack range reach follows the controlling player's movement`() {
        val player = create()
        val session = player.session
        player.hold("iron_spear")
        val boat = session.spawn(Boat, Vec3d(0.5, 64.0, 0.5), 11)
        assertTrue(player.attachment.mount(boat))
        val eye = session.camera.target.eye(boat)
        val entity = session.entity(AABB(0.0, eye.y - 0.5, eye.z + 3.2, 1.0, eye.y + 0.5, eye.z + 3.5))
        assertNull(session.camera.target.attackRange(boat, eye, 4.5))
        player.physics.velocity.z = 2.0
        assertSame((session.camera.target.attackRange(boat, eye, 4.5)!!.result as EntityTarget).entity, entity)
    }

    fun `full valid block coordinate range`() {
        val session = create().session
        val maximum = BlockPosition(33552991, 64, 0)
        val minimum = BlockPosition(-33552976, 64, 0)
        assertEquals(maximum.x, 33552991)
        assertEquals(minimum.x, -33552976)
        session.world.chunks.update(ChunkPosition(2097061, 0), ChunkData(), false)
        session.world[maximum] = stone(session)
        val hit = session.camera.target.blockRay(Vec3d(33552988.5, 64.5, 0.5), Vec3d(33552994.5, 64.5, 0.5)).target as BlockTarget
        assertEquals(hit.blockPosition, maximum)
        assertEquals(TargetHandler.block(Vec3d(-40_000_000.0, 64.0, 40_000_000.0)), BlockPosition(BlockPosition.MIN_X, 64, BlockPosition.MAX_Z))
    }

    fun `sulfur cube holding a body item cannot be picked from inside`() {
        val player = create()
        val session = player.session
        val identifier = minecraft("sulfur_cube")
        val type = session.registries.entityType[identifier] ?: EntityType(identifier, null, 0.49f, 0.49f, factory = SulfurCube)
        val cube = SulfurCube(session, type, EntityData(session), Vec3d(0.5, 65.5, 0.5), EntityRotation.EMPTY)
        cube.startInit()
        session.world.entities.add(10, java.util.UUID.randomUUID(), cube)
        cube.equipment[EquipmentSlots.BODY] = ItemStack(session.registries.item[minecraft("stone")]!!)
        session.camera.target.update()
        assertNull(session.camera.target.target)
        cube.equipment[EquipmentSlots.BODY] = null
        session.camera.target.update()
        assertSame((session.camera.target.target as EntityTarget).entity, cube)
    }

    fun `inside hit`() {
        val player = create()
        player.session.world[BlockPosition(0, 65, 0)] = stone(player.session)
        player.session.camera.target.update()
        val target = player.session.camera.target.target as BlockTarget
        assertEquals(target.position, Vec3d(0.5, eye, 0.5045))
        assertEquals(target.direction, Directions.NORTH)
        assertTrue(target.inside)
    }

    fun `miss at the range is filtered`() {
        val player = create(pitch = -90.0f)
        player.session.camera.target.update()
        val miss = player.session.camera.target.result as MissTarget
        assertEquals(miss.position, Vec3d(0.5, 70.12000000476837, 0.5))
        assertEquals(miss.direction, Directions.UP)
        assertEquals(miss.blockPosition, BlockPosition(0, 70, 0))
    }

    fun `unfiltered ray miss faces the start`() {
        val player = create(pitch = -90.0f)
        val ray = player.session.camera.target.blockRay(Vec3d(0.5, eye, 0.5), Vec3d(0.5, 70.12000000476837, 0.5)).target as MissTarget
        assertEquals(ray.direction, Directions.DOWN)
    }

    fun `traversal tie and corner hit`() {
        val player = create()
        player.session.world[BlockPosition(1, 1, 0)] = stone(player.session)
        val target = player.session.camera.target.blockRay(Vec3d(0.5, 0.5, 0.5), Vec3d(2.5, 2.5, 0.5)).target as BlockTarget
        assertEquals(target.blockPosition, BlockPosition(1, 1, 0))
        assertEquals(target.position, Vec3d(1.0, 1.0, 0.5))
        assertEquals(target.direction, Directions.WEST)
    }

    fun `traversal visits y before x on a tie`() {
        val player = create()
        player.session.world[BlockPosition(1, 0, 0)] = stone(player.session)
        player.session.world[BlockPosition(0, 1, 0)] = stone(player.session)
        val target = player.session.camera.target.blockRay(Vec3d(0.5, 0.5, 0.5), Vec3d(2.5, 2.5, 0.5)).target as BlockTarget
        assertEquals(target.blockPosition, BlockPosition(0, 1, 0))
    }

    fun `fluids are ignored by the tick ray and found by item rays`() {
        val player = create()
        val session = player.session
        session.world[BlockPosition(0, 65, 2)] = InteractionSpecUtil.state(session, "water")
        session.world[BlockPosition(0, 65, 3)] = InteractionSpecUtil.state(session, "water").withProperties(BlockProperties.FLUID_LEVEL to 1)
        session.camera.target.update()
        assertTrue(session.camera.target.result is MissTarget)
        assertTrue(session.camera.target.fluidRay(TargetHandler.FluidModes.NONE) is MissTarget)
        val source = session.camera.target.fluidRay(TargetHandler.FluidModes.SOURCE_ONLY) as BlockTarget
        assertEquals(source.blockPosition, BlockPosition(0, 65, 2))
        assertEquals(source.direction, Directions.NORTH)

        session.world[BlockPosition(0, 65, 2)] = null
        assertTrue(session.camera.target.fluidRay(TargetHandler.FluidModes.SOURCE_ONLY) is MissTarget)
        assertEquals((session.camera.target.fluidRay(TargetHandler.FluidModes.ANY) as BlockTarget).blockPosition, BlockPosition(0, 65, 3))
    }

    fun `attack range ray follows the head yaw`() {
        val player = create()
        val entity = player.session.entity(AABB(0.0, 65.0, 4.0, 1.0, 66.0, 4.4))
        player.hold("iron_spear")
        player.physics.forceSetHeadYaw(0.0f)
        player.physics.forceSetRotation(EntityRotation(90.0f, 0.0f))
        player.session.camera.target.update()
        assertSame((player.session.camera.target.result as EntityTarget).entity, entity)
    }

    fun `a redirectable arrow can be picked only while not in the ground`() {
        val session = create().session
        val arrow = session.spawn(Arrow, Vec3d(0.5, 65.0, 2.5))
        assertFalse(TargetHandler.canPick(arrow))
        session.tags = TagManager(mapOf(MinecraftTagTypes.ENTITY_TYPE to TagList(mapOf(minecraft("redirectable_projectile") to Tag(setOf(arrow.type))))))
        assertTrue(TargetHandler.canPick(arrow))
        arrow.inGround = true
        assertFalse(TargetHandler.canPick(arrow))
    }

    fun `a projectile still hits a redirectable arrow in the ground`() {
        val session = create().session
        val arrow = session.spawn(Arrow, Vec3d(6.5, 65.0, 2.5))
        session.tags = TagManager(mapOf(MinecraftTagTypes.ENTITY_TYPE to TagList(mapOf(minecraft("redirectable_projectile") to Tag(setOf(arrow.type))))))
        arrow.inGround = true
        val snowball = session.spawn(ThrownSnowball, Vec3d(6.5, 65.0, 0.5), id = 11)
        val hitTest = Projectile::class.declaredMemberFunctions.single { it.name == "hitTest" }.apply { isAccessible = true }
        val hit = hitTest.call(snowball, Vec3d(0.0, 0.0, 3.0)) as Projectile.Hit
        assertFalse(TargetHandler.canPick(arrow))
        assertSame(hit.entity, arrow)
    }

    fun `falling fluid levels share one shape`() {
        val player = create(pitch = 15.0f)
        val session = player.session
        val water = InteractionSpecUtil.state(session, "water")
        session.world[BlockPosition(0, 64, 3)] = water.withProperties(BlockProperties.FLUID_LEVEL to 8)
        session.world[BlockPosition(0, 65, 3)] = water
        assertEquals((session.camera.target.fluidRay(TargetHandler.FluidModes.ANY) as BlockTarget).direction, Directions.NORTH)

        session.world[BlockPosition(0, 65, 3)] = null
        session.world[BlockPosition(0, 64, 3)] = water.withProperties(BlockProperties.FLUID_LEVEL to 9)
        val reused = session.camera.target.fluidRay(TargetHandler.FluidModes.ANY) as BlockTarget
        assertEquals(reused.blockPosition, BlockPosition(0, 64, 3))
        assertEquals(reused.direction, Directions.NORTH)
    }

    fun `fluid modes`() {
        val player = create()
        val session = player.session
        assertEquals(TargetHandler.fluidMode(org.libreblock.data.container.stack.ItemStack(InteractionSpecUtil.item(session, "bucket"))), TargetHandler.FluidModes.SOURCE_ONLY)
        assertEquals(TargetHandler.fluidMode(org.libreblock.data.container.stack.ItemStack(InteractionSpecUtil.item(session, "water_bucket"))), TargetHandler.FluidModes.NONE)
        assertEquals(TargetHandler.fluidMode(org.libreblock.data.container.stack.ItemStack(InteractionSpecUtil.item(session, "oak_boat"))), TargetHandler.FluidModes.ANY)
        assertEquals(TargetHandler.fluidMode(org.libreblock.data.container.stack.ItemStack(InteractionSpecUtil.item(session, "pig_spawn_egg"))), TargetHandler.FluidModes.SOURCE_ONLY)
    }

    fun `border hit on air`() {
        val player = create()
        player.session.world.border.center = de.bixilon.kmath.vec.vec2.d.Vec2d(0.0, 0.0)
        player.session.world.border.setSize(4.0)
        val ray = player.session.camera.target.blockRay(Vec3d(0.5, eye, 0.5), Vec3d(0.5, eye, 4.5), true).target as BlockTarget
        assertTrue(ray.worldBorder)
        assertEquals(ray.position, Vec3d(0.5, eye, 2.0 - 0.000009999999747378752))
        assertEquals(ray.blockPosition, BlockPosition(0, 65, 1))
        assertEquals(ray.direction, Directions.SOUTH)
    }
}
