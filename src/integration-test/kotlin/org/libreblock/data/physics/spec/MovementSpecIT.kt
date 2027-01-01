/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.physics.spec

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.primitive.d
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.StatusEffectInstance
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.TamableAnimal
import org.libreblock.data.entities.entities.animal.horse.Camel
import org.libreblock.data.entities.entities.player.local.HealthCondition
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.player.local.SignatureKeyManagement
import org.libreblock.data.entities.entities.projectile.FireworkRocketEntity
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.data.physics.PhysicsTestUtil.addModifier
import org.libreblock.data.physics.spec.MovementSpecUtil.FLOOR
import org.libreblock.data.physics.spec.MovementSpecUtil.ground
import org.libreblock.data.physics.spec.MovementSpecUtil.packets
import org.libreblock.data.physics.spec.MovementSpecUtil.position
import org.libreblock.data.physics.spec.MovementSpecUtil.set
import org.libreblock.data.physics.spec.MovementSpecUtil.spawn
import org.libreblock.data.physics.spec.MovementSpecUtil.state
import org.libreblock.data.physics.spec.MovementSpecUtil.tag
import org.libreblock.data.physics.spec.MovementSpecUtil.tick
import org.libreblock.data.physics.spec.MovementSpecUtil.velocity
import org.libreblock.data.physics.spec.MovementSpecUtil.world
import org.libreblock.data.registries.blocks.handler.entity.EntityCollisionHandler
import org.libreblock.data.registries.blocks.properties.BedParts
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.updates.ShapeUpdates
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.effects.movement.MovementEffect
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.armor.extra.ElytraItem
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.scoreboard.TeamCollisionRules
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.WorldTestUtil.initialize
import org.libreblock.data.world.chunk.chunk.ChunkData
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.gui.rendering.camera.view.person.FirstPersonView
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.physics.input.MovementInput
import org.libreblock.physics.parts.CollisionMovementPhysics.collide
import org.libreblock.physics.parts.EntityPushPhysics.pushBy
import org.libreblock.physics.parts.JumpPhysics.getJumpPower
import org.libreblock.physics.parts.OutOfBlockPusher.tryPushOutOfBlock
import org.libreblock.physics.parts.climbing.ClimbingPhysics
import org.libreblock.physics.parts.elytra.ElytraPhysics.applyFireworkBoost
import org.libreblock.physics.parts.input.InputPhysics.getGroundSpeed
import org.libreblock.physics.submersion.SubmersionState
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.tick.Ticks.Companion.ticks
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.c2s.play.entity.EntityActionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.ConfirmTeleportC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.PositionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.PositionRotationC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.RotationC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.vehicle.VehicleInputC2SP
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil
import org.libreblock.protocol.packets.s2c.play.entity.EntityAnimationS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.PlayerRotationS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.PositionRotationS2CP
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.test.IT
import org.libreblock.test.testEntryGamemode
import org.libreblock.test.testGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.UUID
import kotlin.time.Duration

@Test(groups = ["physics"], dependsOnGroups = ["block"])
class MovementSpecIT {
    private val forward = PlayerMovementInput(forward = true)

    private fun LocalPlayerEntity.effect(type: org.libreblock.data.registries.effects.StatusEffectType, amplifier: Int = 0) {
        effects += StatusEffectInstance(type, amplifier, 10000.ticks)
    }

    fun `1 standing still starts the tick not on ground`() {
        val player = world().spawn(onGround = true)
        player.tick()
        player.position(0.5, FLOOR, 0.5)
        player.velocity(0.0, -0.0784, 0.0)
        player.ground(false)
    }

    fun `2 standing still settles on ground`() {
        val player = world().spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true)
        player.tick()
        player.position(0.5, FLOOR, 0.5)
        player.velocity(0.0, -0.0784, 0.0)
        player.ground(true)
    }

    fun `3 to 5 walking forward`() {
        val player = world().spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true, input = forward)
        player.tick()
        player.position(0.5, FLOOR, 0.598)
        player.velocity(0.0, -0.0784, 0.053508)
        player.ground(true)
        player.tick()
        player.position(0.5, FLOOR, 0.749508)
        player.velocity(0.0, -0.0784, 0.082723368)
        player.tick()
        player.position(0.5, FLOOR, 0.9302314)
        player.velocity(0.0, -0.0784, 0.098675)
    }

    fun `the position stays with the client while its packets are switched off`() {
        val session = world()
        val player = session.spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true, input = forward)
        session.packets()
        session.profiles.rendering.movement.packetSending = false
        try {
            player.tick(3)
            assertEquals(session.packets().filter { it is PositionC2SP || it is PositionRotationC2SP || it is RotationC2SP }, emptyList<Any>())
        } finally {
            session.profiles.rendering.movement.packetSending = true
        }
        player.tick(count = 1)
        assertTrue(session.packets().any { it is PositionC2SP || it is PositionRotationC2SP })
    }

    fun `6 and 7 jumping`() {
        val player = world().spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true, input = PlayerMovementInput(jump = true))
        player.tick()
        player.position(0.5, FLOOR + 0.42, 0.5)
        player.velocity(0.0, 0.3332, 0.0)
        player.ground(false)
        player.tick(5)
        player.position(0.5, FLOOR + 1.2522, 0.5, 1.0E-4)
        player.velocity(0.0, -0.07544, 0.0, 1.0E-5)
        player.ground(false)
    }

    fun `8 sprint jump`() {
        val player = world().spawn(velocity = Vec3d(0.0, -0.0784, 0.21586), onGround = true, input = PlayerMovementInput(forward = true, jump = true, sprint = true))
        player.isSprinting = true
        player.tick()
        player.position(0.5, FLOOR + 0.42, 1.04326)
        player.velocity(0.0, 0.3332, 0.29662)
        player.ground(false)
    }

    private fun waterWorld(): PlaySession {
        val session = world()
        session.world.fill(BlockPosition(-8, 64, -8), BlockPosition(8, 72, 8), session.state("water"))
        return session
    }

    fun `9 still water sinks`() {
        val player = waterWorld().spawn(y = 66.0)
        player.tick()
        player.position(0.5, 66.0, 0.5)
        player.velocity(0.0, -0.005, 0.0)
    }

    fun `10 water falling`() {
        val player = waterWorld().spawn(y = 66.0, velocity = Vec3d(0.0, -0.009, 0.0))
        player.tick()
        player.velocity(0.0, -0.0122, 0.0)
    }

    fun `11 water jump`() {
        val player = waterWorld().spawn(y = 66.0, input = PlayerMovementInput(jump = true))
        player.tick()
        player.position(0.5, 66.04, 0.5)
        player.velocity(0.0, 0.027, 0.0)
    }

    fun `12 cobweb`() {
        val session = world()
        session[0, 66, 0] = session.state("cobweb")
        val player = session.spawn(y = 66.0)
        player.tick()
        player.physics().velocity.put(Vec3d(0.0, -1.0, 0.0))
        player.tick()
        player.position(0.5, 66.0 - 0.05, 0.5)
        player.velocity(0.0, -0.0784, 0.0)
    }

    fun `13 cobweb jump`() {
        val session = world()
        session[0, 64, 0] = session.state("cobweb")
        val player = session.spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true)
        player.tick()
        player.physics().velocity.put(Vec3d.EMPTY)
        player.input = PlayerMovementInput(jump = true)
        player.tick()
        player.position(0.5, FLOOR + 0.021, 0.5)
        player.velocity(0.0, -0.0784, 0.0)
    }

    fun `14 powder snow`() {
        val session = world()
        session[0, 66, 0] = session.state("powder_snow")
        val player = session.spawn(y = 66.0)
        player.tick()
        player.physics().velocity.put(Vec3d(0.0, -0.1, 0.0))
        player.tick()
        player.position(0.5, 66.0 - 0.15, 0.5)
        player.velocity(0.0, -0.0784, 0.0)
    }

    private fun bubbles(from: Int, to: Int, drag: Boolean): PlaySession {
        val session = world()
        session.world.fill(BlockPosition(-3, from, -3), BlockPosition(3, to, 3), session.state("water"))
        val column = session.state("bubble_column").withProperties(BlockProperties.BUBBLE_COLUMN_DRAG to drag)
        session.world.fill(BlockPosition(0, from, 0), BlockPosition(0, to, 0), column)
        return session
    }

    fun `15 upward bubble column inside`() {
        val player = bubbles(10, 20, false).spawn(y = 12.5, velocity = Vec3d(0.0, -0.0784, 0.0))
        player.tick()
        player.position(0.5, 12.4216, 0.5)
        player.velocity(0.0, 0.11228, 0.0)
    }

    fun `71 upward bubble column over two blocks`() {
        val player = bubbles(10, 20, false).spawn(y = 12.1, velocity = Vec3d(0.0, -0.0784, 0.0))
        player.tick()
        player.position(0.5, 12.0216, 0.5)
        player.velocity(0.0, 0.05228, 0.0)
    }

    fun `72 upward bubble column order when rising`() {
        val player = bubbles(8, 10, false).spawn(y = 8.95, velocity = Vec3d(0.0, 0.9, 0.0))
        player.tick()
        player.position(0.5, 9.85, 0.5)
        player.velocity(0.0, 0.8, 0.0)
    }

    fun `16 above a downward bubble column`() {
        val session = world()
        session[0, 10, 0] = session.state("bubble_column").withProperties(BlockProperties.BUBBLE_COLUMN_DRAG to true)
        val player = session.spawn(y = 10.95)
        player.tick()
        player.velocity(0.0, -0.1084, 0.0)
    }

    fun `17 ladder climbing`() {
        val session = world()
        session[0, 66, 0] = session.state("ladder")
        session.tag(ClimbingPhysics.TAG, "ladder")
        val player = session.spawn(y = 66.0, input = PlayerMovementInput(jump = true))
        player.tick()
        player.velocity(0.0, 0.1176, 0.0)
        player.tick()
        player.position(0.5, 66.1176, 0.5)
    }

    fun `18 ladder holding shift`() {
        val session = world()
        session[0, 66, 0] = session.state("ladder")
        session.tag(ClimbingPhysics.TAG, "ladder")
        val player = session.spawn(y = 66.0, velocity = Vec3d(0.0, -0.5, 0.0), input = PlayerMovementInput(sneak = true))
        player.tick()
        player.position(0.5, 66.0, 0.5)
        player.velocity(0.0, -0.0784, 0.0)
    }

    private fun LocalPlayerEntity.glide() {
        equipment[EquipmentSlots.CHEST] = ItemStack(session.registries.item[ElytraItem]!!)
        isFlyingWithElytra = true
    }

    fun `19 gliding`() {
        val player = world().spawn(y = 100.0, velocity = Vec3d(0.0, 0.0, 1.0))
        player.glide()
        player.tick()
        player.velocity(0.0, -0.01764, 0.991782)
        player.position(0.5, 100.0 - 0.01764, 0.5 + 0.991782)
    }

    fun `a tiny gliding descent in empty air does not count as a collision`() {
        val player = world().spawn(y = 100.0)
        player.attributes.getOrCreate(MinecraftAttributes.GRAVITY).base = 0.0000002
        player.glide()

        player.tick(1)

        player.position(0.5, 100.0 - 4.41E-8, 0.5 + 4.455E-9, 1.0E-12)
        player.velocity(0.0, -4.41E-8, 4.455E-9, 1.0E-12)
        player.ground(false)
        assertFalse(player.physics().verticalCollision)
    }

    fun `20 firework boost`() {
        val player = world().spawn(y = 100.0, velocity = Vec3d(0.0, 0.0, 1.0))
        player.physics().applyFireworkBoost()
        player.velocity(0.0, 0.0, 1.35)
    }

    fun `an attached firework boosts the gliding player once, in its own tick`() {
        val session = world()
        val player = session.spawn(y = 100.0, velocity = Vec3d(0.0, 0.0, 1.0))
        player.id = 0
        player.glide()
        val firework = session.attachedFirework(player.id)
        firework.forceTick()
        player.velocity(0.0, 0.0, 1.35)
        assertEquals(firework.physics.velocity.z, player.physics().velocity.z)
        player.tick()
        val boosted = world().spawn(y = 100.0, velocity = Vec3d(0.0, 0.0, 1.35))
        boosted.glide()
        boosted.tick()
        player.velocity(boosted.physics().velocity.x, boosted.physics().velocity.y, boosted.physics().velocity.z, 1.0E-12)
    }

    fun `attached firework uses current yaw and the holding arm at foot height`() {
        val session = world()
        val player = session.spawn(y = 100.0)
        player.id = 0
        player.glide()
        val firework = session.attachedFirework(player.id)
        val stack = ItemStack(session.registries.item[FireworkRocketEntity.identifier]!!)

        fun offset(yaw: Float, x: Double, z: Double) {
            player.physics.oldRotation = EntityRotation(-110.0f, -31.0f)
            player.physics.forceSetRotation(EntityRotation(yaw, 44.0f))
            player.setHeadRotation(-50.0f)
            firework.forceTick()
            val delta = firework.physics.position - player.physics.position
            assertEquals(delta.x, x, 1e-6)
            assertEquals(delta.y, 0.0)
            assertEquals(delta.z, z, 1e-6)
        }

        player.equipment[EquipmentSlots.MAIN_HAND] = stack
        offset(0.0f, -0.4924076, 0.0868031)
        player.equipment[EquipmentSlots.OFF_HAND] = stack
        player.equipment[EquipmentSlots.MAIN_HAND] = null
        offset(0.0f, 0.4924076, 0.0868031)
        player.equipment[EquipmentSlots.MAIN_HAND] = stack
        offset(90.0f, -0.0868031, -0.4924076)

        assertFalse(firework.rendersAt(0.0, 1.0))
        player.isFlyingWithElytra = false
        firework.forceTick()
        assertEquals(firework.physics.position, player.physics.position)
    }

    fun `an unresolved attached firework keeps its position and velocity`() {
        val session = world()
        val firework = session.attachedFirework(999)
        val origin = firework.physics.position
        val velocity = Vec3d(0.1, 0.2, 0.3)
        firework.setVelocity(velocity)
        firework.forceTick()
        assertEquals(firework.physics.position, origin)
        assertEquals(Vec3d(firework.physics.velocity), velocity)
        assertFalse(firework.rendersAt(0.0, 1.0))
    }

    private fun PlaySession.attachedFirework(entityId: Int): FireworkRocketEntity {
        val rocket = FireworkRocketEntity(this, registries.entityType[FireworkRocketEntity]!!, EntityData(this), Vec3d(0.5, 100.0, 0.5), EntityRotation.EMPTY)
        rocket.init()
        rocket.data[FireworkRocketEntity.ATTACHED_ENTITY_DATA] = entityId
        world.entities.add(1000, null, rocket)
        return rocket
    }

    fun `21 slime landing`() {
        val session = world()
        session[0, 63, 0] = session.state("slime_block")
        val player = session.spawn(velocity = Vec3d(0.0, -1.0, 0.0), onGround = true)
        player.tick()
        player.velocity(0.0, 0.9016, 0.0)
    }

    fun `29 and 76 flying keeps the effective gravity for the landing bounce`() {
        val session = world()
        val player = session.spawn()
        player.abilities = player.abilities.copy(allowFly = true, flying = true)
        assertEquals(player.physics().getEffectiveGravity(-0.05), 0.08, 1.0E-9)
        assertEquals(player.physics().getRestitution(session.state("slime_block"), true, -0.05), 0.0)
        assertEquals(player.physics().getRestitution(session.state("slime_block"), true, -0.09), 1.0)
    }

    fun `76 landing on air keeps the gravity threshold`() {
        val session = world()
        val player = session.spawn()
        player.attributes.getOrCreate(MinecraftAttributes.BOUNCINESS).base = 0.5
        for (state in listOf(null, session.state("cave_air"), session.state("void_air"))) {
            assertEquals(player.physics().getRestitution(state, true, -0.05), 0.0, "$state")
            assertEquals(player.physics().getRestitution(state, true, -0.09), 0.5, "$state")
        }
    }

    fun `76 sneaking keeps the ceiling bounce but not the horizontal one`() {
        val session = world(null)
        session[0, 66, 0] = IT.BLOCK_1
        session.world.fill(BlockPosition(-1, 64, 1), BlockPosition(1, 65, 1), IT.BLOCK_1)
        val player = session.spawn(y = 64.1, z = 0.65, velocity = Vec3d(0.0, 0.5, 0.3), input = PlayerMovementInput(sneak = true))
        player.attributes.getOrCreate(MinecraftAttributes.BOUNCINESS).base = 0.5
        player.tick()
        player.velocity(0.0, ((0.2 * 0.08 - 0.5) * 0.996 * 0.5 - 0.08) * 0.98, 0.0)
    }

    fun `22 bed landing`() {
        val session = world()
        session[0, 63, 0] = session.state("red_bed")
        val player = session.spawn(y = 63.5625, velocity = Vec3d(0.0, -1.0, 0.0), onGround = true)
        player.tick()
        player.velocity(0.0, 0.6566, 0.0)
    }

    private fun vanilla(name: String) = CreativeTestUtil.vanilla.block[minecraft(name)]!!.states.default

    /** physics/movement 75 and block/properties, Movement factors: the restitution is the block property. */
    fun `75 shelf mushroom landing`() {
        val session = world(null)
        session[0, 63, 0] = vanilla("shelf_mushroom")
        val player = session.spawn(y = 63.6875, z = 0.78125, velocity = Vec3d(0.0, -1.0, 0.0), onGround = true)
        player.tick()
        player.position(0.5, 63.6875, 0.78125)
        player.velocity(0.0, 0.6566, 0.0)
    }

    fun `75 and 78 straw bed landing`() {
        val session = world(null)
        session[0, 63, 0] = vanilla("straw_bed")
        val player = session.spawn(y = 63.3125, velocity = Vec3d(0.0, -1.0, 0.0), onGround = true)
        player.tick()
        player.velocity(0.0, -0.0784, 0.0)
        player.ground(true)
    }

    fun `23 honey slide`() {
        val session = world(null)
        session[0, 70, 0] = session.state("honey_block")
        val player = session.spawn(x = 1.27, y = 70.5, velocity = Vec3d(0.0, -1.0, 0.1))
        player.tick()
        player.velocity(0.0, -0.1274, 0.1 * 0.91f * 0.05)
    }

    fun `24 slow falling`() {
        val player = world().spawn(y = 100.0, velocity = Vec3d(0.0, -1.0, 0.0))
        player.effect(MovementEffect.SlowFalling)
        player.tick()
        player.position(0.5, 99.0, 0.5)
        player.velocity(0.0, -0.9898, 0.0)
    }

    fun `117 slow falling fall distance`() {
        val player = world().spawn(y = 100.0, velocity = Vec3d(0.0, -1.0, 0.0))
        player.effect(MovementEffect.SlowFalling)
        player.physics().fallDistance = 5.0f
        player.tick()
        assertEquals(player.physics().fallDistance, 1.0f, 1.0E-6f)
    }

    fun `25 levitation`() {
        val player = world().spawn(y = 100.0)
        player.effect(MovementEffect.Levitation)
        player.tick()
        player.position(0.5, 100.0, 0.5)
        player.velocity(0.0, 0.0098, 0.0)
    }

    fun `65 and 66 levitation amplifier 1`() {
        val player = world().spawn(onGround = true)
        player.effect(MovementEffect.Levitation, 1)
        player.tick()
        player.position(0.5, FLOOR, 0.5)
        player.velocity(0.0, 0.0196, 0.0)
        player.ground(false)
        player.tick()
        player.position(0.5, FLOOR + 0.0196, 0.5)
        player.velocity(0.0, 0.0349664, 0.0)
    }

    fun `31 to 33 movement speed modifiers`() {
        val player = world().spawn()
        player.addModifier(MinecraftAttributes.MOVEMENT_SPEED, 0.2, 0)
        assertEquals(player.attributes[MinecraftAttributes.MOVEMENT_SPEED], 0.12, 1.0E-7)
        val slow = world().spawn()
        slow.addModifier(MinecraftAttributes.MOVEMENT_SPEED, -0.15, 0)
        assertEquals(slow.attributes[MinecraftAttributes.MOVEMENT_SPEED], 0.085, 1.0E-7)
        val sprint = world().spawn()
        sprint.isSprinting = true
        assertEquals(sprint.attributes[MinecraftAttributes.MOVEMENT_SPEED], 0.13, 1.0E-7)
    }

    fun `34 jump boost power`() {
        val player = world().spawn(onGround = true)
        val base = player.physics().getJumpPower()
        player.effect(MovementEffect.JumpBoost, 1)
        assertEquals(player.physics().getJumpPower() - base, 0.2, 1.0E-6)
    }

    fun `35 ice acceleration`() {
        val player = world(null).spawn()
        assertEquals(player.physics().getGroundSpeed(0.98f), 0.0229496f, 1.0E-7f)
    }

    fun `36 soul sand`() {
        val player = world(null).let { it.world.fill(BlockPosition(-8, 63, -8), BlockPosition(8, 63, 8), it.state("soul_sand")); it }.spawn(y = 63.875, velocity = Vec3d(0.0, -0.0784, 0.15), onGround = true)
        player.tick()
        player.velocity(0.0, -0.0784, 0.15 * 0.4 * 0.546)
    }

    fun `37 honey jump power`() {
        val session = world(null)
        session.world.fill(BlockPosition(-8, 63, -8), BlockPosition(8, 63, 8), session.state("honey_block"))
        val player = session.spawn(y = 63.9375, onGround = true)
        player.physics().updateSupportingBlock(true, Vec3d.EMPTY)
        assertEquals(player.physics().getJumpPower(), 0.21, 1.0E-6)
    }

    private fun terminal(input: PlayerMovementInput, displacement: Double, velocity: Double) {
        val player = world().spawn(z = -30.0, velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true, input = input)
        player.tick(99)
        val before = player.physics().position.z
        player.tick()
        assertEquals(player.physics().position.z - before, displacement, 1.0E-5)
        assertEquals(player.physics().velocity.z, velocity, 1.0E-5)
    }

    fun `38 walking terminal velocity`() = terminal(forward, 0.21586, 0.11786)
    fun `39 sprinting terminal velocity`() = terminal(PlayerMovementInput(forward = true, sprint = true), 0.280617, 0.1532167)
    fun `40 sneaking terminal velocity`() = terminal(PlayerMovementInput(forward = true, sneak = true), 0.06476, 0.03536)

    fun `41 player input byte`() {
        assertEquals(VehicleInputC2SP.flagsOf(PlayerMovementInput(forward = true, jump = true, sneak = true, sprint = true)), 113)
    }

    fun `42 to 44 teleport relative arithmetic`() {
        assertEquals(PositionRotationS2CP.relativePosition(Vec3d(10.0, 5.0, 5.0), Vec3d(2.0, 7.0, 7.0), PositionRotationS2CP.RELATIVE_X), Vec3d(12.0, 7.0, 7.0))
        assertEquals(PositionRotationS2CP.relativeRotation(EntityRotation(90.0f, 0.0f), 10.0f, true, 0.0f, false).yaw, 100.0f)
        assertEquals(PositionRotationS2CP.relativeRotation(EntityRotation(0.0f, 0.0f), 0.0f, false, 100.0f, false).pitch, 90.0f)
    }

    fun `47 sprint command`() {
        val player = world().spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true, input = PlayerMovementInput(forward = true, sprint = true))
        player.session.packets()
        player.tick(1)
        val packets = player.session.packets()
        assertTrue(packets.any { it is EntityActionC2SP && it.action == EntityActionC2SP.EntityActions.START_SPRINTING && it.entityId == player.id }, packets.toString())
        assertTrue(packets.indexOfFirst { it is VehicleInputC2SP } < packets.indexOfFirst { it is EntityActionC2SP })
    }

    /** The first tick of sneaking out of a sprint ([sprint]) or from rest: whether the sprint goes on, and the step. */
    private fun sneakStep(protocol: Int, sprint: Boolean, flying: Boolean = false): Pair<Boolean, Double> {
        val session = world()
        (session.connection as TestNetwork).serverProtocol = protocol
        val velocity = Vec3d(0.0, if (flying) 0.0 else -0.0784, if (sprint) 0.1532167 else 0.0)
        val player = session.spawn(y = if (flying) 80.0 else 64.0, velocity = velocity, onGround = !flying, input = PlayerMovementInput(forward = sprint, sprint = sprint))
        if (flying) player.abilities = player.abilities.copy(allowFly = true, flying = true)
        player.tick(1)
        assertEquals(player.isSprinting, sprint)
        val before = player.physics.position.z
        player.input = PlayerMovementInput(forward = true, sprint = sprint, sneak = true)
        player.tick(1)
        return player.isSprinting to player.physics.position.z - before
    }

    fun `the sneak key slows at once and ends a sprint on servers before 1_14`() {
        for (protocol in intArrayOf(47, 110, 210, 315, 316, 340, 404)) {
            val (sprints, step) = sneakStep(protocol, true)
            assertFalse(sprints, "$protocol")
            assertEquals(step, 0.1532167 + 0.0294, 1.0E-4, "$protocol")
            assertEquals(sneakStep(protocol, false).second, 0.0294, 1.0E-4, "$protocol")
        }
        for (protocol in intArrayOf(477, 754, 767, ProtocolDefinition.PROTOCOL_VERSION)) {
            val (sprints, step) = sneakStep(protocol, true)
            assertTrue(sprints, "$protocol")
            assertEquals(step, 0.280617, 1.0E-4, "$protocol")
            assertEquals(sneakStep(protocol, false).second, 0.098, 1.0E-4, "$protocol")
        }
    }

    fun `the sneak key ends a sprint in flight on servers before 1_14 and slows flying only before 1_9`() {
        val (slow, normal) = listOf(47, 340).map { sneakStep(it, false, flying = true).second }
        assertEquals(slow / normal, 0.3, 1.0E-4)
        assertEquals(sneakStep(ProtocolDefinition.PROTOCOL_VERSION, false, flying = true).second, normal, 1.0E-9)
        assertEquals(listOf(47, 340, 477, ProtocolDefinition.PROTOCOL_VERSION).map { sneakStep(it, true, flying = true).first }, listOf(false, false, true, true))
    }

    fun `a server before 1_21_2 is told of a sprint before the sneak key`() {
        fun order(protocol: Int): List<Boolean> {
            val session = world()
            (session.connection as TestNetwork).serverProtocol = protocol
            val player = session.spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true, input = PlayerMovementInput(forward = true, sprint = true))
            session.packets()
            player.tick(1)
            val packets = session.packets().map { it is EntityActionC2SP }
            player.tick(1)
            assertFalse(session.packets().any { it is VehicleInputC2SP || it is EntityActionC2SP })
            return packets.take(2)
        }
        for (protocol in intArrayOf(47, 316, 340, 767)) assertEquals(order(protocol), listOf(true, false), "$protocol")
        for (protocol in intArrayOf(768, ProtocolDefinition.PROTOCOL_VERSION)) assertEquals(order(protocol), listOf(false, true), "$protocol")
    }

    fun `49 and 50 position threshold`() {
        val player = world().spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true)
        player.tick(1)
        player.session.packets()
        player.forceTeleport(player.physics().position + Vec3d(0.0001, 0.0, 0.0))
        player.tick(1)
        assertFalse(player.session.packets().any { it is PositionC2SP || it is PositionRotationC2SP })
        player.forceTeleport(player.physics().position + Vec3d(0.0003, 0.0, 0.0))
        player.tick(1)
        assertTrue(player.session.packets().any { it is PositionC2SP })
    }

    fun `51 airborne walking`() {
        val player = world().spawn(y = 100.0, input = forward)
        player.tick()
        player.position(0.5, 100.0, 0.5196)
        assertEquals(player.physics().velocity.z, 0.017836, 1.0E-6)
    }

    fun `52 airborne sprinting`() {
        val player = world().spawn(y = 100.0, input = PlayerMovementInput(forward = true, sprint = true))
        player.isSprinting = true
        player.tick()
        player.position(0.5, 100.0, 0.52548)
        assertEquals(player.physics().velocity.z, 0.023187, 1.0E-6)
    }

    fun `53 shallow water does not block the ground jump`() {
        val session = world()
        session[0, 64, 0] = session.state("water").withProperties(BlockProperties.FLUID_LEVEL to 5)
        val player = session.spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true, input = PlayerMovementInput(jump = true))
        player.tick()
        player.position(0.5, FLOOR + 0.42, 0.5, 1.0E-5)
    }

    fun `54 deep water liquid jump`() {
        val session = world()
        session[0, 64, 0] = session.state("water").withProperties(BlockProperties.FLUID_LEVEL to 3)
        val player = session.spawn(onGround = true, input = PlayerMovementInput(jump = true))
        player.tick()
        player.position(0.5, FLOOR + 0.04, 0.5)
        player.velocity(0.0, 0.027, 0.0)
    }

    fun `55 suffocation push`() {
        val session = world()
        session.tag(minecraft("causes_suffocation"), "stone")
        session[0, 64, 0] = IT.BLOCK_1
        val player = session.spawn()
        player.physics().tryPushOutOfBlock()
        player.velocity(0.1, 0.0, 0.0, 0.0)
    }

    fun `69 suffocation push ignores yaw`() {
        val session = world()
        session.tag(minecraft("causes_suffocation"), "stone")
        session[0, 64, 0] = IT.BLOCK_1
        val player = session.spawn(yaw = 90.0f)
        player.physics().tryPushOutOfBlock()
        player.velocity(0.1, 0.0, 0.0, 0.0)
    }

    fun `70 suffocation push with blocked neighbour`() {
        val session = world()
        session.tag(minecraft("causes_suffocation"), "stone")
        for (y in 64..65) {
            session[0, y, 0] = IT.BLOCK_1
            session[1, y, 0] = IT.BLOCK_1
        }
        val player = session.spawn(yaw = 90.0f)
        player.physics().tryPushOutOfBlock()
        player.velocity(-0.1, 0.0, 0.1, 0.0)
    }

    private fun PlaySession.pusher(x: Double, team: Team? = null): LivingEntity {
        val uuid = UUID.randomUUID()
        val mob = registries.entityType[minecraft("zombie")]!!.build(this, Vec3d(x, FLOOR, 0.5), EntityRotation.EMPTY, EntityData(this), null)!!.apply { init() } as LivingEntity
        mob._uuid = uuid
        if (team != null) {
            scoreboard.teams[team.name] = team
            scoreboard.join(team, uuid.toString())
        }
        return mob
    }

    fun `77 team rules for living pushes`() {
        val own = Team("A", collisions = TeamCollisionRules.PUSH_MATES)
        val mates = world()
        val player = mates.spawn(x = 1.0)
        mates.scoreboard.teams[own.name] = own
        mates.scoreboard.join(own, player.additional.name)
        player.physics().pushBy(mates.pusher(0.5, own))
        player.velocity(0.0, 0.0, 0.0, 0.0)

        val enemies = world()
        val enemy = enemies.spawn(x = 1.0)
        val enemyTeam = Team("B")
        enemies.scoreboard.teams[enemyTeam.name] = enemyTeam
        enemies.scoreboard.join(enemyTeam, enemy.additional.name)
        enemy.physics().pushBy(enemies.pusher(0.5, Team("A", collisions = TeamCollisionRules.PUSH_MATES)))
        enemy.velocity(0.5 * 0.05f / kotlin.math.sqrt(0.5), 0.0, 0.0, 1.0E-12)
        assertEquals(enemy.physics().velocity.x, 0.0353553, 1.0E-7)

        val alone = world()
        val single = alone.spawn(x = 1.0)
        single.physics().pushBy(alone.pusher(0.5, Team("C", collisions = TeamCollisionRules.PUSH_ENEMIES)))
        single.velocity(0.0, 0.0, 0.0, 0.0)
    }

    fun `a tamed wolf pushes by the team of its owner`() {
        for ((rule, pushed) in listOf(TeamCollisionRules.NEVER to false, null to true)) {
            val session = world()
            val player = session.spawn(x = 1.0)
            val owner = session.pusher(10.5, rule?.let { Team("A", collisions = it) })
            session.world.entities.add(50, owner.uuid, owner)
            val wolf = session.registries.entityType[minecraft("wolf")]!!.build(session, Vec3d(0.5, FLOOR, 0.5), EntityRotation.EMPTY, EntityData(session), UUID.randomUUID())!!.apply { init() } as TamableAnimal
            wolf.loadOwner(owner.uuid)
            player.physics().pushBy(wolf)
            assertEquals(player.physics().velocity.x > 0.0, pushed, "$rule")
        }
    }

    fun `102 minimum push separation`() {
        val near = world()
        val player = near.spawn(x = 0.5 + 0.00999999)
        player.physics().pushBy(near.pusher(0.5))
        player.velocity(0.0, 0.0, 0.0, 0.0)
        val far = world()
        val pushed = far.spawn(x = 0.5 + 0.0099999998)
        pushed.physics().pushBy(far.pusher(0.5))
        assertTrue(pushed.physics().velocity.x > 0.0)
    }

    fun `5a to 5c pushes run in the pusher's own tick and frozen entities do not push`() {
        val session = world()
        val player = session.spawn(x = 1.0)
        val pusher = session.pusher(0.5)
        session.world.entities.add(1, null, pusher)
        player.velocity(0.0, 0.0, 0.0, 0.0)
        pusher.forceTick()
        player.velocity(0.5 * 0.05f / kotlin.math.sqrt(0.5), 0.0, 0.0, 1.0E-12)

        val boatSession = world()
        val boatPlayer = boatSession.spawn(x = 1.0)
        val boat = boatSession.boat()
        boatSession.world.entities.add(1, null, boat)
        boat.forceTick()
        boatPlayer.velocity(0.5 * 0.05f / kotlin.math.sqrt(0.5), 0.0, 0.0, 1.0E-12)

        val frozen = world()
        val target = frozen.spawn(x = 1.0)
        val zombie = frozen.registries.entityType[minecraft("zombie")]!!.build(frozen, Vec3d(0.5, FLOOR, 0.5), EntityRotation.EMPTY, EntityData(frozen), null)!!.apply { init() }
        frozen.world.entities.add(1, null, zombie)
        frozen.world.ticks.state(20.0f, true)
        frozen.world.ticks.tick()
        assertTrue(zombie.isFrozen)
        target.tick()
        target.velocity(0.0, -0.0784000015258789, 0.0, 1.0E-12)
    }

    private fun PlaySession.boat(position: Vec3d = Vec3d(0.5, FLOOR, 0.5)): Boat {
        val boat = Boat.build(this, (registries.entityType[minecraft("oak_boat")] ?: registries.entityType[Boat])!!, EntityData(this), position, EntityRotation.EMPTY)
        boat.init()
        return boat
    }

    fun `78 and 79 boat push`() {
        val session = world()
        val player = session.spawn(x = 1.5)
        val boat = session.boat()
        session.world.entities.add(1, null, boat)
        boat.forceTick()
        player.velocity(0.05000000074505806, 0.0, 0.0, 0.0)
        val raised = world()
        val above = raised.spawn(x = 1.5, y = FLOOR + 0.1)
        val raisedBoat = raised.boat()
        raised.world.entities.add(1, null, raisedBoat)
        raisedBoat.forceTick()
        above.velocity(0.0, 0.0, 0.0, 0.0)
    }

    private fun autoJump(z: Double, block: BlockPosition, input: PlayerMovementInput, pitch: Float = 0.0f): Boolean {
        val session = world()
        session.world[block] = IT.BLOCK_1
        val player = session.spawn(z = z, velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true, input = input, pitch = pitch)
        player.physics().autoJump = true
        player.tick()
        return player.physics().autoJumpRequest
    }

    fun `56 auto jump`() = assertTrue(autoJump(0.5, BlockPosition(0, 64, 1), forward))
    fun `58 auto jump reaches with the doubled movement`() = assertTrue(autoJump(0.15, BlockPosition(0, 64, 1), forward))
    fun `75 auto jump backwards looking down`() = assertTrue(autoJump(0.5, BlockPosition(0, 64, -1), PlayerMovementInput(backward = true), 90.0f))
    fun `76 no auto jump backwards`() = assertFalse(autoJump(0.5, BlockPosition(0, 64, -1), PlayerMovementInput(backward = true)))

    fun `32b auto jump finds a collidable entity before blocks`() {
        val session = world()
        val shulker = session.registries.entityType[minecraft("shulker")]!!.build(session, Vec3d(0.5, FLOOR, 1.55), EntityRotation.EMPTY, EntityData(session), null)!!.apply { init() }
        session.world.entities.add(1, null, shulker)
        val player = session.spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true, input = forward)
        player.physics().autoJump = true
        player.tick()
        assertTrue(player.physics().autoJumpRequest)
    }

    private fun PlaySession.shulker(y: Double) {
        val shulker = registries.entityType[minecraft("shulker")]!!.build(this, Vec3d(0.5, y, 0.5), EntityRotation.EMPTY, EntityData(this), null)!!.apply { init() }
        world.entities.add(1, null, shulker)
    }

    fun `4 and 100 a collidable entity above the head makes the player crouch`() {
        val session = world()
        session.world.entities.add(1, null, session.boat(Vec3d(0.5, FLOOR + 1.6, 0.5)))
        val player = session.spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true)
        player.tick()
        assertTrue(player.physics().crouching)
        assertEquals(player.pose, Poses.SNEAKING)
    }

    fun `98 a collidable entity in the swimming box keeps the pose`() {
        val session = world()
        session.shulker(FLOOR)
        val player = session.spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true)
        player.pose = Poses.SNEAKING
        player.tick()
        assertEquals(player.pose, Poses.SNEAKING)
    }

    fun `46 a collidable entity above the ledge stops the fluid exit push`() {
        fun exit(blocked: Boolean): Double {
            val session = world()
            session.world.fill(BlockPosition(-8, 64, -8), BlockPosition(8, 64, 8), session.state("water"))
            session[0, 64, 1] = IT.BLOCK_1
            if (blocked) session.world.entities.add(1, null, session.boat(Vec3d(0.5, FLOOR + 2.5, 0.5)))
            val player = session.spawn(y = FLOOR + 0.5, z = 0.69, input = PlayerMovementInput(forward = true, jump = true))
            player.tick()
            return player.physics.velocity.y
        }
        assertEquals(exit(false), 0.30000001192092896, 1.0E-9)
        assertTrue(exit(true) < 0.3)
    }

    fun `46 a waterlogged block above the ledge stops the fluid exit push`() {
        fun exit(waterlogged: Boolean): Double {
            val session = world()
            session.world.fill(BlockPosition(-8, 64, -8), BlockPosition(8, 64, 8), session.state("water"))
            session[0, 64, 1] = IT.BLOCK_1
            session[0, 66, 0] = session.state("oak_sign").withProperties(BlockProperties.WATERLOGGED to waterlogged)
            val player = session.spawn(y = FLOOR + 0.5, z = 0.69, input = PlayerMovementInput(forward = true, jump = true))
            player.tick()
            return player.physics.velocity.y
        }
        assertEquals(exit(false), 0.30000001192092896, 1.0E-9)
        assertTrue(exit(true) < 0.3)
    }

    fun `46 a fence reaching up into the moved box is a collision`() {
        val session = world()
        session[0, 64, 1] = session.state("oak_fence")
        val player = session.spawn(y = FLOOR + 1.1)
        assertFalse(player.physics().doesNotCollide(Vec3d(0.0, 0.0, 0.7)))
        assertTrue(player.physics().doesNotCollide(Vec3d(0.0, 0.5, 0.7)))
    }

    fun `46 an unloaded chunk next to the box does not hide its collisions`() {
        val session = createSession(0)
        session.world.initialize(0)
        session[0, 64, 0] = IT.BLOCK_1
        val player = session.spawn()
        assertFalse(session.world.isSpaceEmpty(player, AABB(0.1, 64.1, 0.1, 0.9, 64.9, 0.9)))
    }

    fun `123c a collidable entity at the target stops the boat landing snap`() {
        fun land(blocked: Boolean): Double {
            val session = world()
            session.world.fill(BlockPosition(-8, 60, -8), BlockPosition(8, 63, 8), session.state("water"))
            val player = session.spawn(y = 63.0)
            val boat = session.boat(Vec3d(0.5, 63.0, 0.5))
            session.world.entities.add(1, null, boat)
            player.attachment.vehicle = boat
            if (blocked) session.world.entities.add(2, null, session.boat(Vec3d(0.5, 63.8, 0.5)))
            boat.forceTick()
            return boat.physics.position.y
        }
        assertTrue(land(false) > 63.0)
        assertEquals(land(true), 63.0)
    }

    fun `39a fluid precheck verifies every covering chunk before returning`() {
        val session = createSession(0)
        val world = session.world
        world.initialize(0)
        world[BlockPosition(1, 64, 1)] = session.state("water")
        val box = AABB(0.0, 64.0, 0.0, 17.0, 65.0, 15.0)
        assertFalse(world.hasFluid(box))
        world.chunks[ChunkPosition(1, 0)] = ChunkData()
        assertTrue(world.hasFluid(box))
    }

    fun `39a fluid update excludes cells outside the widened scanned area`() {
        val session = createSession(0)
        val world = session.world
        world.initialize(0)
        world[BlockPosition(14, 64, 8)] = session.state("water")
        val player = session.spawn(x = 14.5, z = 8.5)
        player.physics().submersion.tick()
        assertTrue(player.physics().inWater)
    }

    fun `57 rotation correction`() {
        val rotation = PositionRotationS2CP.relativeRotation(EntityRotation(90.0f, 0.0f), 10.0f, true, 100.0f, false)
        assertEquals(rotation, EntityRotation(100.0f, 90.0f))
    }

    private fun PlaySession.rotationCorrection(yaw: Float, relativeYaw: Boolean, pitch: Float, relativePitch: Boolean) = PlayerRotationS2CP(PlayInByteBuffer(PlayOutByteBuffer(this).apply {
        writeFloat(yaw)
        writeBoolean(relativeYaw)
        writeFloat(pitch)
        writeBoolean(relativePitch)
    }.toArray(), this))

    fun `137a rotation correction resets old rotation and answers`() {
        val session = world()
        val player = session.spawn(yaw = 30.0f, pitch = 10.0f)
        player.physics.velocity.put(Vec3d(0.1, 0.2, 0.3))
        player.physics.onGround = true
        player.physics.setOld(Vec3d(1.0, 2.0, 3.0), EntityRotation(20.0f, 5.0f))
        session.packets()

        session.rotationCorrection(10.0f, true, 5.0f, true).handle(session)

        assertEquals(player.physics.rotation, EntityRotation(40.0f, 15.0f))
        assertEquals(player.physics.oldRotation, EntityRotation(40.0f, 15.0f))
        assertEquals(player.physics.position, Vec3d(0.5, FLOOR, 0.5))
        assertEquals(player.physics.velocity.unsafe, Vec3d(0.1, 0.2, 0.3))
        val reply = session.packets().filterIsInstance<RotationC2SP>().single()
        assertEquals(reply.rotation, EntityRotation(40.0f, 15.0f))
        assertFalse(reply.onGround)
        assertFalse(reply.horizontalCollision)
    }

    fun `137a rotation correction clamps pitch`() {
        val session = world()
        val player = session.spawn(yaw = 10.0f, pitch = 80.0f)
        session.rotationCorrection(0.0f, false, 100.0f, true).handle(session)
        assertEquals(player.physics.rotation, EntityRotation(0.0f, 90.0f))
        assertEquals(player.physics.oldRotation, EntityRotation(0.0f, 90.0f))
    }

    fun `59 collision axis order`() {
        val session = world()
        session[1, 64, 1] = IT.BLOCK_1
        val player = session.spawn()
        val result = player.physics().collide(Vec3d(0.4, 0.0, 0.3)).unsafe
        assertEquals(result.x, 0.4, 1.0E-9)
        assertEquals(result.z, 0.2, 1.0E-7)
        player.physics().move(Vec3d(0.4, 0.0, 0.3))
        player.position(0.9, FLOOR, 0.7, 1.0E-7)
    }

    fun `60 step up`() {
        val session = world()
        session[1, 64, 0] = session.state("stone_slab")
        val player = session.spawn(onGround = true)
        val result = player.physics().collide(Vec3d(0.4, -0.0784, 0.0)).unsafe
        assertEquals(result.x, 0.4, 1.0E-9)
        assertEquals(result.y, 0.5, 1.0E-7)
        player.physics().move(Vec3d(0.4, -0.0784, 0.0))
        player.position(0.9, FLOOR + 0.5, 0.5)
        player.ground(true)
    }

    /** physics/movement 106 and block/shapes test vector 20: the bamboo collision x6.5–9.5 is moved by the offset (−0.25 at x=0, z=0) to x2.5–5.5. */
    fun `106 collision shape moved by offset`() {
        val session = world()
        session[0, 64, 0] = vanilla("bamboo")
        val player = session.spawn(x = -0.5, z = 0.25)
        assertEquals(player.physics().collide(Vec3d(1.0, 0.0, 0.0)).x, 2.5 / 16.0 + 0.2, 1.0E-7)
    }

    private fun edge(sneak: Boolean, y: Double = FLOOR, onGround: Boolean = true, fall: Float = 0.0f): MVec3d {
        val session = world(null)
        session[0, 63, 0] = IT.BLOCK_1
        val player = session.spawn(y = y, onGround = onGround, input = PlayerMovementInput(sneak = sneak))
        player.physics().fallDistance = fall
        val movement = MVec3d(0.8, 0.0, 0.0)
        player.physics().adjustMovementForSneaking(movement)
        return movement
    }

    fun `61 sneaking edge protection`() {
        assertEquals(edge(true).x, 0.75, 1.0E-9)
        assertEquals(edge(false).x, 0.8)
        val session = world(null)
        session[0, 63, 0] = IT.BLOCK_1
        val player = session.spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true, input = PlayerMovementInput(sneak = true))
        player.physics().move(Vec3d(0.8, 0.0, 0.0))
        player.position(1.25, FLOOR, 0.5, 1.0E-9)
    }

    fun `85 and 86 edge protection in the air`() {
        assertEquals(edge(true, FLOOR + 0.3, false, 0.2f).x, 0.75, 1.0E-9)
        assertEquals(edge(true, FLOOR + 0.5, false, 0.2f).x, 0.8)
    }

    fun `113 and 114 floor probe finds a fence reaching up from the cell below`() {
        val session = world(null)
        session[0, 63, 0] = session.state("oak_fence")
        val player = session.spawn(y = FLOOR + 0.9, input = PlayerMovementInput(sneak = true))
        val movement = MVec3d(0.95, 0.0, 0.0)
        player.physics().adjustMovementForSneaking(movement)
        assertEquals(movement.x, 0.4, 1.0E-9)
    }

    fun `114 floor probe includes a collidable entity`() {
        val session = world(null)
        val boat = session.boat()
        boat.forceTeleport(Vec3d(0.2875, FLOOR - 0.5625, 0.5))
        session.world.entities.add(1, null, boat)
        val player = session.spawn(onGround = true, input = PlayerMovementInput(sneak = true))
        val movement = MVec3d(0.8, 0.0, 0.0)
        player.physics().adjustMovementForSneaking(movement)
        assertEquals(movement.x, 0.75, 1.0E-9)
    }

    fun `54 swimming pitch sees fluid in a waterlogged block`() {
        val session = world()
        session[0, 65, 0] = session.state("oak_sign").withProperties(BlockProperties.WATERLOGGED to true)
        val player = session.spawn(y = 64.2, pitch = -30.0f)
        player.isSwimming = true
        player.physics().travel(MovementInput())
        player.velocity(0.0, -0.049, 0.0, 1.0E-6)
    }

    fun `70 sweet berry bush skips foxes and bees`() {
        val session = world()
        val state = session.state("sweet_berry_bush")
        val position = BlockPosition(0, 64, 0)
        for (name in listOf("fox", "bee")) {
            val entity = session.registries.entityType[minecraft(name)]!!.build(session, Vec3d(0.5, FLOOR, 0.5), EntityRotation.EMPTY, EntityData(session), null)!!.apply { init() }
            entity.physics().fallDistance = 2.0f
            (state.block as EntityCollisionHandler).onEntityCollision(entity, entity.physics(), position, state)
            assertEquals(entity.physics().fallDistance, 2.0f)
            assertEquals(entity.physics().movementMultiplier, Vec3d.EMPTY)
        }
        val pig = session.registries.entityType[minecraft("pig")]!!.build(session, Vec3d(0.5, FLOOR, 0.5), EntityRotation.EMPTY, EntityData(session), null)!!.apply { init() } as LivingEntity
        pig.physics().fallDistance = 2.0f
        (state.block as EntityCollisionHandler).onEntityCollision(pig, pig.physics(), position, state)
        assertEquals(pig.physics().fallDistance, 0.0f)
        val slow = pig.physics().movementMultiplier
        assertEquals(listOf(slow.x, slow.y, slow.z), listOf(0.8f.d, 0.75, 0.8f.d))
    }

    fun `62 and 63 fluid currents`() {
        assertEquals(SubmersionState.impulse(Vec3d.EMPTY, listOf(Triple(Vec3d(0.002, 0.0, 0.0), 1, 0.014))), Vec3d.EMPTY)
        val impulse = SubmersionState.impulse(Vec3d.EMPTY, listOf(Triple(Vec3d(0.14285714, 0.0, 0.0), 1, 0.014)))
        assertEquals(impulse.x, 0.0045, 1.0E-12)
        assertEquals(impulse.z, 0.0)
    }

    private fun jumpCeiling(release: Int): LocalPlayerEntity {
        val session = world()
        session[0, 66, 0] = IT.BLOCK_1
        return session.spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true, input = PlayerMovementInput(jump = true))
    }

    fun `73 jump delay while holding jump`() {
        val player = jumpCeiling(0)
        player.tick()
        player.position(0.5, FLOOR + 0.2, 0.5, 1.0E-6)
        player.velocity(0.0, -0.0784, 0.0)
        player.ground(false)
        player.tick()
        player.position(0.5, FLOOR + 0.1216, 0.5, 1.0E-6)
        player.velocity(0.0, -0.155232, 0.0)
        player.tick()
        player.position(0.5, FLOOR, 0.5)
        player.ground(true)
        for (tick in 4..10) {
            player.tick()
            player.position(0.5, FLOOR, 0.5)
        }
        player.tick()
        player.position(0.5, FLOOR + 0.2, 0.5, 1.0E-6)
        player.ground(false)
    }

    fun `74 releasing jump clears the delay`() {
        val player = jumpCeiling(2)
        player.tick()
        player.input = PlayerMovementInput()
        player.tick()
        player.input = PlayerMovementInput(jump = true)
        player.tick()
        player.position(0.5, FLOOR, 0.5)
        player.tick()
        player.position(0.5, FLOOR + 0.2, 0.5, 1.0E-6)
        player.velocity(0.0, -0.0784, 0.0)
        player.ground(false)
    }

    fun `80 tiny clip is no collision`() {
        val session = world()
        session[2, 64, 0] = IT.BLOCK_1
        val player = session.spawn(x = 1.400005, onGround = true)
        player.physics().velocity.put(Vec3d(0.3, 0.0, 0.0))
        player.physics().move(Vec3d(0.3, 0.0, 0.0))
        assertFalse(player.physics().horizontalCollision)
        assertEquals(player.physics().velocity.x, 0.3)
    }

    fun `81 no glide start while gliding`() {
        val player = world().spawn(y = 100.0)
        player.glide()
        player.tick()
        player.session.packets()
        player.input = PlayerMovementInput(jump = true)
        player.tick()
        assertFalse(player.session.packets().any { it is EntityActionC2SP && it.action == EntityActionC2SP.EntityActions.START_ELYTRA_FLYING })
    }

    fun `84 rotation correction is still reported by the regular send`() {
        val player = world().spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true)
        player.tick(1)
        player.session.packets()
        player.forceRotate(EntityRotation(10.0f, 0.0f))
        player.tick(1)
        val packets = player.session.packets()
        assertTrue(packets.any { it is RotationC2SP && it.rotation.yaw == 10.0f || it is PositionRotationC2SP && it.rotation.yaw == 10.0f }, packets.toString())
    }

    fun `87 slow falling in still water`() {
        val player = waterWorld().spawn(y = 66.0)
        player.effect(MovementEffect.SlowFalling)
        player.tick()
        player.position(0.5, 66.0, 0.5)
        player.velocity(0.0, -0.003, 0.0)
    }

    fun `88 flying through a cobweb`() {
        val session = world()
        session[0, 66, 0] = session.state("cobweb")
        session[0, 66, 1] = session.state("cobweb")
        val player = session.spawn(y = 66.0, velocity = Vec3d(0.0, 0.0, 0.5))
        player.abilities = player.abilities.copy(allowFly = true, flying = true)
        player.tick()
        player.position(0.5, 66.0, 1.0)
        player.velocity(0.0, 0.0, 0.455)
    }

    fun `89 fluid test box`() {
        val session = world()
        session[1, 64, 0] = session.state("water")
        val outside = session.spawn(x = 0.7005)
        outside.tick()
        assertEquals(outside.physics().submersion[session.registries.fluid.water], 0.0)
        val inside = session.spawn(x = 0.7015)
        inside.tick()
        assertEquals(inside.physics().submersion[session.registries.fluid.water], 8.0 / 9.0, 1.0E-6)
        assertFalse(inside.physics().eyeInWater)
    }

    private fun eyeInWater(y: Double): Boolean {
        val session = world()
        session[0, 65, 0] = session.state("water")
        val player = session.spawn(y = y)
        player.abilities = player.abilities.copy(allowFly = true, flying = true)
        assertEquals(player.physics.eyeY, y + 1.62f)
        player.tick()
        return player.physics().eyeInWater
    }

    fun `39a eye y uses the standing eye height`() {
        assertEquals(world().spawn().physics.eyeY, 65.62000000476837)
        assertTrue(eyeInWater(FLOOR + 0.2))
        assertFalse(eyeInWater(FLOOR + 0.3))
    }

    fun `39a swimming follows the swimmable fluid tag`() {
        for ((tagged, fluid, swimmable) in listOf(
            Triple(null, "water", true),
            Triple(null, "lava", false),
            Triple("water", "water", true),
            Triple("water", "lava", false),
            Triple("lava", "water", false),
            Triple("lava", "lava", true),
        )) {
            val session = world()
            if (tagged != null) session.tags = TagManager(mapOf(MinecraftTagTypes.FLUID to TagList(mapOf(minecraft("swimmable") to Tag<RegistryItem>(setOf(session.registries.fluid[minecraft(tagged)]!!))))))
            session.world.fill(BlockPosition(-4, 64, -4), BlockPosition(4, 70, 4), session.state(fluid))
            val message = "$fluid with $tagged tagged"

            val sneaking = session.spawn(y = 66.0, input = PlayerMovementInput(forward = true, sneak = true))
            sneaking.tick(3)
            sneaking.input = PlayerMovementInput(forward = true, sneak = true, sprint = true)
            sneaking.tick()
            assertEquals(sneaking.isSprinting, swimmable, message)

            val player = session.spawn(y = 66.0, input = PlayerMovementInput(forward = true, sprint = true))
            player.tick(4)
            assertTrue(player.isSprinting, message)
            assertEquals(player.isSwimming, swimmable, message)
            player.pose = Poses.SWIMMING
            assertEquals(player.physics().isVisuallyCrawling, !swimmable, message)
        }
    }

    private fun shallow(flying: Boolean): LocalPlayerEntity {
        val session = world()
        session.world.fill(BlockPosition(-4, 64, -4), BlockPosition(4, 64, 4), session.state("water"))
        session[0, 64, 0] = null
        val player = session.spawn(x = 0.79, y = if (flying) FLOOR + 0.2 else FLOOR, velocity = if (flying) Vec3d.EMPTY else Vec3d(0.0, -0.0784, 0.0), onGround = !flying, input = PlayerMovementInput(forward = true))
        if (flying) player.abilities = player.abilities.copy(allowFly = true, flying = true)
        player.tick()
        assertTrue(player.physics().inWater)
        assertFalse(player.physics().eyeInWater)
        session.world.fill(BlockPosition(-4, 65, -4), BlockPosition(4, 65, 4), session.state("water"))
        player.isSprinting = true
        player.tick()
        assertTrue(player.physics().eyeInWater)
        return player
    }

    fun `90 and 91 shallow water stops sprinting for one tick`() {
        val player = shallow(false)
        assertFalse(player.isSprinting)
        player.input = PlayerMovementInput(forward = true, sprint = true)
        player.tick()
        assertTrue(player.isSprinting)
    }

    fun `92 flying allows shallow water`() = assertTrue(shallow(true).isSprinting)

    fun `95 supporting block decides the friction`() {
        val session = world(null)
        session[0, 63, 0] = session.state("ice")
        session[1, 63, 0] = IT.BLOCK_1
        val player = session.spawn(x = 0.9, velocity = Vec3d(0.0, -0.0784, 0.1), onGround = true)
        player.physics().updateSupportingBlock(true, Vec3d.EMPTY)
        assertEquals(player.physics().supportingBlock, BlockPosition(0, 63, 0))
        player.tick()
        assertEquals(player.physics().velocity.z, 0.1 * (0.98f * 0.91f), 1.0E-6)
    }

    fun `96 to 99 supporting block ties and clearing`() {
        val session = world(null)
        session[0, 63, 0] = IT.BLOCK_1
        session[1, 63, 0] = IT.BLOCK_1
        val player = session.spawn(x = 1.0, onGround = true)
        player.physics().updateSupportingBlock(true, Vec3d.EMPTY)
        assertEquals(player.physics().supportingBlock, BlockPosition(1, 63, 0))
        session[0, 63, 1] = IT.BLOCK_1
        session[1, 63, 1] = IT.BLOCK_1
        player.forceTeleport(Vec3d(1.0, FLOOR, 1.0))
        player.physics().updateSupportingBlock(true, Vec3d.EMPTY)
        assertEquals(player.physics().supportingBlock, BlockPosition(1, 63, 1))
        player.physics().updateSupportingBlock(false, null)
        assertNull(player.physics().supportingBlock)

        val boat = world(null).spawn(x = 5.5, onGround = true)
        boat.physics().updateSupportingBlock(true, Vec3d.EMPTY)
        assertNull(boat.physics().supportingBlock)
        assertEquals(boat.physics().getOnPosition(EntityPhysics.FRICTION_OFFSET), BlockPosition(5, 63, 0))
    }

    fun `97 supporting block tie on z`() {
        val session = world(null)
        session[0, 63, 0] = IT.BLOCK_1
        session[0, 63, 1] = IT.BLOCK_1
        val player = session.spawn(z = 1.0, onGround = true)
        player.physics().updateSupportingBlock(true, Vec3d.EMPTY)
        assertEquals(player.physics().supportingBlock, BlockPosition(0, 63, 1))
    }

    fun `103 and 104 hovering on ground`() {
        val player = world().spawn(y = FLOOR + 0.0001, velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true)
        for (tick in 0 until 3) {
            player.tick()
            player.position(0.5, FLOOR + 0.0001, 0.5, 0.0)
            player.velocity(0.0, -0.0784, 0.0)
            player.ground(true)
        }
        val lower = world().spawn(y = FLOOR + 0.001, velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true)
        lower.tick()
        lower.position(0.5, FLOOR, 0.5, 0.0)
        lower.ground(true)
    }

    fun `105 camera on another entity decays the input`() {
        val player = world().spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true)
        val other = LocalPlayerEntity(player.session.account, player.session, SignatureKeyManagement(player.session, player.session.account))
        player.testGamemode(Gamemodes.SPECTATOR)
        player.session.camera.entity = other
        player.physics().input.forwards = 0.98f
        player.physics().input.jumping = true
        player.tick()
        assertEquals(player.physics().input.forwards, 0.98f * 0.98f)
        player.tick()
        assertEquals(player.physics().input.forwards, 0.98f * 0.98f * 0.98f)
        assertTrue(player.physics().input.jumping)
    }

    fun `17 and 128 keys are read while the camera is another entity`() {
        val session = world()
        val context = EntityRendererTestUtil.createContext(session)
        val player = session.spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true)
        player.testGamemode(Gamemodes.SPECTATOR)
        session.camera.entity = session.boat(Vec3d(8.5, FLOOR, 8.5))
        val keys = PlayerMovementInput(forward = true, sprint = true)
        FirstPersonView(context.camera).onInput(keys, Duration.ZERO)
        session.packets()
        player.tick(1)
        assertTrue(player.isSprinting)
        assertEquals(player.physics().input.forwards, 0.0f)
        assertEquals(session.packets().filterIsInstance<VehicleInputC2SP>().map { it.flags }, listOf(VehicleInputC2SP.flagsOf(keys)))
    }

    fun `3 and 128 a sneak key pressed between ticks counts from the tick that tells the server`() {
        val session = world()
        val context = EntityRendererTestUtil.createContext(session)
        val player = session.spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true)
        val view = FirstPersonView(context.camera)
        view.onInput(PlayerMovementInput(), Duration.ZERO)
        player.tick(1)
        session.packets()
        view.onInput(PlayerMovementInput(sneak = true), Duration.ZERO)
        assertFalse(player.isSneaking)
        player.tick(1)
        assertTrue(player.isSneaking)
        assertEquals(session.packets().filterIsInstance<VehicleInputC2SP>().map { it.flags }, listOf(VehicleInputC2SP.SNEAK))
        view.onInput(PlayerMovementInput(), Duration.ZERO)
        assertTrue(player.isSneaking)
        player.tick(1)
        assertFalse(player.isSneaking)
    }

    private val bed = LivingEntity::class.java.getDeclaredField("BED_POSITION_DATA").apply { isAccessible = true }.get(null) as EntityDataField

    private fun PlaySession.bed(name: String): BlockState {
        val foot = vanilla(name).withProperties(BlockProperties.FACING to Directions.NORTH, BlockProperties.BED_PART to BedParts.FOOT, BlockProperties.BED_OCCUPIED to true)
        world.neighborShapeUpdater = ShapeUpdates.UPDATER
        this[0, 64, 0] = foot
        this[0, 64, -1] = foot.withProperties(BlockProperties.BED_PART to BedParts.HEAD)
        return foot
    }

    private fun PlaySession.wake(player: LocalPlayerEntity) {
        world.entities.add(7, null, player)
        PlayPacketTestUtil.read(this, "07 00", ::EntityAnimationS2CP).handle(this)
    }

    fun `a sleeping position places the player above the bed without touching its velocity`() {
        val session = world()
        session.bed("red_bed")
        val player = session.spawn(velocity = Vec3d(0.3, 0.1, 0.2))
        player.data[bed] = BlockPosition(0, 64, -1)
        player.position(0.5, 64.6875, -0.5)
        player.velocity(0.3, 0.1, 0.2)
        session.bed("straw_bed")
        player.data[bed] = BlockPosition(0, 64, -1)
        player.position(0.5, 64.375, -0.5)
    }

    fun `a sleeping villager keeps its velocity until a motion packet arrives`() {
        val session = world()
        session.registries.parent = CreativeTestUtil.vanilla
        session.bed("red_bed")
        val villager = session.registries.entityType[minecraft("villager")]!!.build(session, Vec3d(0.5, FLOOR, 2.5), EntityRotation.EMPTY, EntityData(session), null) as LivingEntity
        villager.init()
        session.world.entities.add(50, null, villager)
        villager.physics.velocity.put(Vec3d(0.1, 0.0, 0.0))
        villager.data[bed] = BlockPosition(0, 64, -1)
        assertEquals(villager.physics.position, Vec3d(0.5, 64.6875, -0.5))
        assertEquals(villager.physics.velocity.unsafe, Vec3d(0.1, 0.0, 0.0))
        villager.tick()
        assertTrue(villager.isSleeping)
        assertEquals(villager.physics.velocity.x, 0.098, 1.0E-9)
        assertEquals(villager.physics.velocity.y, 0.0)
        assertEquals(villager.physics.velocity.z, 0.0)
    }

    fun `a sleeper drops onto a coloured bed and bounces`() {
        val session = world()
        session.bed("red_bed")
        val player = session.spawn(y = 70.0)
        player.data[bed] = BlockPosition(0, 64, -1)
        player.tick()
        player.position(0.5, 64.6875, -0.5)
        player.velocity(0.0, -0.0784, 0.0)
        player.tick()
        player.position(0.5, 64.6091, -0.5)
        player.velocity(0.0, -0.155232, 0.0)
        player.tick()
        player.position(0.5, 64.5625, -0.5)
        player.velocity(0.0, 0.052556, 0.0)
        assertTrue(player.isSleeping)
    }

    fun `a sleeping position without a whole bed does not place the player and ends on the first tick`() {
        val session = world()
        session.bed("straw_bed")
        session[0, 64, 0] = null
        val player = session.spawn(z = 5.5)
        player.data[bed] = BlockPosition(0, 64, -1)
        player.position(0.5, FLOOR, 5.5)
        player.tick()
        assertFalse(player.isSleeping)
        assertEquals(player.pose, Poses.STANDING)
    }

    fun `waking on a straw bed removes the head and frees the foot`() {
        val session = world()
        val foot = session.bed("straw_bed")
        val player = session.spawn(velocity = Vec3d(0.0, 0.1, 0.0))
        player.data[bed] = BlockPosition(0, 64, -1)
        session.wake(player)
        assertNull(session.world[BlockPosition(0, 64, -1)])
        assertEquals(session.world[BlockPosition(0, 64, 0)], foot.withProperties(BlockProperties.BED_OCCUPIED to false))
    }

    fun `waking on a coloured bed keeps it and stands up next to it`() {
        val session = world()
        val foot = session.bed("red_bed").withProperties(BlockProperties.BED_OCCUPIED to false)
        val player = session.spawn(velocity = Vec3d(0.0, 0.1, 0.0), yaw = 30.0f, pitch = 20.0f)
        player.data[bed] = BlockPosition(0, 64, -1)
        player.pose = Poses.SLEEPING
        player.refreshDimensions()
        session.wake(player)
        assertEquals(session.world[BlockPosition(0, 64, 0)], foot)
        assertEquals(session.world[BlockPosition(0, 64, -1)], foot.withProperties(BlockProperties.BED_PART to BedParts.HEAD))
        player.position(1.5, FLOOR, -0.5)
        player.velocity(0.0, 0.1, 0.0)
        assertEquals(player.physics.rotation.yaw, 90.0f, 1.0E-4f)
        assertEquals(player.physics.rotation.pitch, 0.0f)
        assertEquals(player.pose, Poses.STANDING)
        assertEquals(player.physics.aabb!!.let { it.max.y - it.min.y }, 1.8, 1.0E-6)
        assertFalse(player.isSleeping)
    }

    private fun PlaySession.asleep(ticks: Int): LocalPlayerEntity {
        bed("red_bed")
        val player = spawn(yaw = 30.0f)
        player.data[bed] = BlockPosition(0, 64, -1)
        player.tick(ticks)
        assertEquals(player.sleepTimer.value, ticks)
        return player
    }

    fun `cleared data ends the sleep where the player is and the timer goes on to its end`() {
        val session = world()
        val player = session.asleep(40)
        val position = player.physics.position
        player.data[bed] = null
        assertFalse(player.isSleeping)
        assertEquals(player.pose, Poses.SLEEPING)
        assertEquals(player.physics.position, position)
        assertEquals(session.world[BlockPosition(0, 64, 0)]!![BlockProperties.BED_OCCUPIED], true)
        player.tick()
        assertEquals(player.sleepTimer.value, 41)
        assertEquals(player.pose, Poses.STANDING)
        player.tick(59)
        assertEquals(player.sleepTimer.value, 100)
        player.tick(9)
        assertEquals(player.sleepTimer.value, 109)
        player.tick()
        assertEquals(player.sleepTimer.value, 0)
    }

    fun `the wake animation fills the timer and stands the player up`() {
        val session = world()
        val player = session.asleep(40)
        session.wake(player)
        assertFalse(player.isSleeping)
        assertEquals(player.sleepTimer.value, 100)
        player.position(1.5, FLOOR, -0.5)
        player.tick(9)
        assertEquals(player.sleepTimer.value, 109)
        player.tick()
        assertEquals(player.sleepTimer.value, 0)
    }

    fun `a position packet moves a sleeper without waking it and the view still turns by the bed`() {
        val session = world()
        val context = EntityRendererTestUtil.createContext(session)
        val player = session.asleep(5)
        PositionRotationS2CP(PlayInByteBuffer(PlayOutByteBuffer(session).apply {
            writeVarInt(3)
            writeVec3d(Vec3d(100.0, 70.0, 100.0))
            writeVec3d(Vec3d.EMPTY)
            writeFloat(12.0f)
            writeFloat(0.0f)
            writeInt(0)
        }.toArray(), session)).handle(session)
        player.position(100.0, 70.0, 100.0)
        assertTrue(player.isSleeping)
        assertEquals(session.packets().filterIsInstance<ConfirmTeleportC2SP>().map { it.teleportId }, listOf(3))
        assertEquals(player.bedFacing, Directions.NORTH)
        player.tick()
        assertTrue(player.isSleeping)
        assertEquals(player.pose, Poses.SLEEPING)
        assertEquals(player.sleepTimer.value, 6)
        assertEquals(FirstPersonView(context.camera).place(false).second, EntityRotation(0.0f, 0.0f))
    }

    fun `a pose alone does not end the sleep`() {
        val player = world().asleep(3)
        player.pose = Poses.STANDING
        assertTrue(player.isSleeping)
        player.tick()
        assertEquals(player.pose, Poses.SLEEPING)
        assertEquals(player.sleepTimer.value, 4)
    }

    fun `a sleep ended by the first tick leaves no timer`() {
        val player = world().spawn(z = 5.5)
        player.data[bed] = BlockPosition(0, 64, -1)
        player.tick()
        assertFalse(player.isSleeping)
        assertEquals(player.sleepTimer.value, 0)
        player.tick()
        assertEquals(player.sleepTimer.value, 0)
    }

    fun `109 sideways input`() {
        val left = world().spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true, input = PlayerMovementInput(left = true))
        left.tick()
        left.position(0.598, FLOOR, 0.5)
        left.velocity(0.053508, -0.0784, 0.0)
        val right = world().spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true, input = PlayerMovementInput(right = true))
        right.tick()
        right.position(0.402, FLOOR, 0.5)
        right.velocity(-0.053508, -0.0784, 0.0)
    }

    fun `110 forward at yaw 90`() {
        val player = world().spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true, input = forward, yaw = 90.0f)
        player.tick()
        player.position(0.402, FLOOR, 0.5)
        player.velocity(-0.053508, -0.0784, 0.0, 1.0E-6)
        assertEquals(player.physics().position.z, 0.5)
        assertEquals(player.physics().velocity.z, 0.0)
    }

    fun `111 diagonal input`() {
        val player = world().spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true, input = PlayerMovementInput(forward = true, right = true))
        player.tick()
        player.position(0.4292893, FLOOR, 0.5707107)
        player.velocity(-0.0386080, -0.0784, 0.0386080)
        assertEquals(player.physics().input.forwards, 0.70710677f, 0.0f)
        assertEquals(player.physics().input.sideways, -0.70710677f, 0.0f)
    }

    fun `112 input dead zone`() {
        assertEquals(MovementInput(forwards = 0.0003f).getVelocity(0.1f, 0.0f), Vec3d.EMPTY)
        assertEquals(MovementInput(forwards = 0.0004f).getVelocity(0.1f, 0.0f).z, 0.00004, 1.0E-9)
    }

    fun `113 slime walking`() {
        val session = world()
        session.world.fill(BlockPosition(-4, 63, -4), BlockPosition(4, 63, 4), session.state("slime_block"))
        val player = session.spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true, input = forward)
        player.tick()
        player.position(0.5, FLOOR, 0.54134375)
        player.velocity(0.0, -0.0784, 0.012511)
        player.ground(true)
    }

    fun `114 slab on slime`() {
        val session = world()
        session[0, 63, 0] = session.state("slime_block")
        session[0, 64, 0] = session.state("stone_slab")
        val player = session.spawn(y = 64.5, velocity = Vec3d(0.0, -1.0, 0.1), onGround = true)
        player.physics().updateSupportingBlock(true, Vec3d.EMPTY)
        player.tick()
        player.position(0.5, 64.5, 0.6)
        player.velocity(0.0, -0.0784, 0.0728)
        player.ground(true)
    }

    fun `115 and 116 teleport velocity rotation`() {
        val yaw = PositionRotationS2CP.rotate(Vec3d(0.0, 0.0, 1.0), EntityRotation(0.0f, 0.0f), EntityRotation(90.0f, 0.0f))
        assertEquals(yaw, Vec3d(-1.0, 0.0, 0.0))
        val pitch = PositionRotationS2CP.rotate(Vec3d(0.0, 0.0, 1.0), EntityRotation(0.0f, 0.0f), EntityRotation(0.0f, 90.0f))
        assertEquals(pitch, Vec3d(0.0, -1.0, 0.0))
    }

    fun `flight toggles on a second jump press within 7 ticks`() {
        val player = world().spawn(y = 70.0)
        player.abilities = player.abilities.copy(allowFly = true)
        player.input = PlayerMovementInput(jump = true)
        player.tick()
        player.input = PlayerMovementInput()
        player.tick(5)
        player.input = PlayerMovementInput(jump = true)
        player.tick()
        assertTrue(player.abilities.flying)
        val late = world().spawn(y = 70.0)
        late.abilities = late.abilities.copy(allowFly = true)
        late.input = PlayerMovementInput(jump = true)
        late.tick()
        late.input = PlayerMovementInput()
        late.tick(6)
        late.input = PlayerMovementInput(jump = true)
        late.tick()
        assertFalse(late.abilities.flying)
    }

    fun `flying vertical input`() {
        val player = world().spawn(y = 70.0, input = PlayerMovementInput(jump = true))
        player.abilities = player.abilities.copy(allowFly = true, flying = true)
        player.tick()
        player.position(0.5, 70.15, 0.5)
        player.velocity(0.0, 0.09, 0.0)
    }

    fun `5, 23, 150, 151 and 153 a spectator switch on ground carries the ground velocity without collision`() {
        val player = world().spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true)
        player.tick()
        player.velocity(0.0, -0.0784, 0.0)
        player.testGamemode(Gamemodes.SPECTATOR)
        player.abilities = Gamemodes.SPECTATOR.rewrite(player.abilities)
        player.tick()
        player.position(0.5, FLOOR - 0.0784, 0.5)
        player.velocity(0.0, -0.0784 * 0.6, 0.0)
        player.tick(9)
        player.position(0.5, FLOOR - 0.0784 * (1.0 - Math.pow(0.6, 7.0)) / 0.4, 0.5)
        player.velocity(0.0, 0.0, 0.0)
        assertTrue(player.abilities.flying)
    }

    fun `3a, 5a, 60, 100 and 153 spectator rules follow the local game mode, not the list entry`() {
        val spectator = world().apply { this[0, 64, 1] = IT.BLOCK_1; this[0, 65, 1] = IT.BLOCK_1 }.spawn(velocity = Vec3d(0.0, 0.0, 1.0))
        spectator.localGamemode = Gamemodes.SPECTATOR
        spectator.abilities = Gamemodes.SPECTATOR.rewrite(spectator.abilities)
        spectator.tick()
        assertEquals(spectator.physics.position.z, 1.5, 1.0E-6)

        val survivor = world().apply { this[0, 64, 1] = IT.BLOCK_1; this[0, 65, 1] = IT.BLOCK_1 }.spawn(velocity = Vec3d(0.0, 0.0, 1.0))
        survivor.testEntryGamemode(Gamemodes.SPECTATOR)
        survivor.tick()
        assertEquals(survivor.physics.position.z, 0.7, 1.0E-6)
    }

    private fun localSpectator(player: LocalPlayerEntity) = player.apply {
        testEntryGamemode(Gamemodes.SURVIVAL)
        localGamemode = Gamemodes.SPECTATOR
    }

    private fun entrySpectator(player: LocalPlayerEntity) = player.apply {
        testEntryGamemode(Gamemodes.SPECTATOR)
        localGamemode = Gamemodes.SURVIVAL
    }

    fun `the local player's spectator test reads its entry, its movement reads the local mode`() {
        val local = localSpectator(world().spawn())
        assertFalse(local.isSpectator)
        assertTrue(local.isLocalSpectator)
        assertTrue(local.physics().movesAsSpectator)

        val entry = entrySpectator(world().spawn())
        assertTrue(entry.isSpectator)
        assertFalse(entry.isLocalSpectator)
        assertFalse(entry.physics().movesAsSpectator)
    }

    fun `60 climbing follows the local game mode`() {
        assertFalse(localSpectator(world().spawn()).physics().canClimb())
        assertTrue(entrySpectator(world().spawn()).physics().canClimb())
    }

    fun `121 the on-ground state follows the local game mode`() {
        val local = localSpectator(world().spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true))
        local.ground(false)

        val entry = entrySpectator(world().spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true))
        entry.ground(true)
        entry.tick()
        entry.position(0.5, FLOOR, 0.5)
        entry.ground(true)
    }

    fun `150 forced flight follows the local game mode`() {
        val local = localSpectator(world().spawn(y = 70.0))
        local.tick()
        assertTrue(local.abilities.flying)

        val entry = entrySpectator(world().spawn(y = 70.0))
        entry.tick()
        assertFalse(entry.abilities.flying)
    }

    fun `150 landing ends flight only outside the local spectator mode`() {
        val local = localSpectator(world().spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true))
        local.abilities = local.abilities.copy(allowFly = true, flying = true)
        local.tick(3)
        assertTrue(local.abilities.flying)

        val entry = entrySpectator(world().spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true))
        entry.abilities = entry.abilities.copy(allowFly = true, flying = true)
        entry.tick(3)
        assertFalse(entry.abilities.flying)
    }

    fun `100 the preferred pose without a fit test follows the local game mode`() {
        val local = localSpectator(world().apply { this[0, 65, 0] = IT.BLOCK_1 }.spawn())
        local.abilities = Gamemodes.SPECTATOR.rewrite(local.abilities)
        local.tick()
        assertEquals(local.pose, Poses.STANDING)

        val entry = entrySpectator(world().apply { this[0, 65, 0] = IT.BLOCK_1 }.spawn())
        entry.tick()
        assertEquals(entry.pose, Poses.SWIMMING)
    }

    fun `3a the suffocation push follows the local game mode`() {
        val local = localSpectator(world().apply { this[0, 64, 0] = IT.BLOCK_1; tag(minecraft("causes_suffocation"), "stone") }.spawn())
        local.physics().tryPushOutOfBlock()
        local.velocity(0.0, 0.0, 0.0, 0.0)

        val entry = entrySpectator(world().apply { this[0, 64, 0] = IT.BLOCK_1; tag(minecraft("causes_suffocation"), "stone") }.spawn())
        entry.physics().tryPushOutOfBlock()
        entry.velocity(0.1, 0.0, 0.0, 0.0)
    }

    fun `56a the inside-block pass follows the local game mode`() {
        val local = localSpectator(world().apply { this[0, 66, 0] = state("cobweb") }.spawn(y = 66.0))
        local.abilities = Gamemodes.SPECTATOR.rewrite(local.abilities)
        local.tick()
        local.physics().velocity.put(Vec3d(0.0, -1.0, 0.0))
        local.tick()
        assertTrue(local.physics.position.y < 65.5, "cobweb ignored: ${local.physics.position.y}")

        val entry = entrySpectator(world().apply { this[0, 66, 0] = state("cobweb") }.spawn(y = 66.0))
        entry.tick()
        entry.physics().velocity.put(Vec3d(0.0, -1.0, 0.0))
        entry.tick()
        entry.position(0.5, 66.0 - 0.05, 0.5)
        entry.velocity(0.0, -0.0784, 0.0)
    }

    fun `153 the collision-free move follows the local game mode`() {
        val local = localSpectator(world().spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true))
        local.physics().move(Vec3d(0.0, -1.0, 0.0))
        local.position(0.5, FLOOR - 1.0, 0.5)

        val entry = entrySpectator(world().spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true))
        entry.physics().move(Vec3d(0.0, -1.0, 0.0))
        entry.position(0.5, FLOOR, 0.5)
    }

    fun `20a and 153 a spectator move clears the collision flags and the supporting block`() {
        val player = world().spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true)
        player.tick()
        assertTrue(player.physics().verticalCollision)
        assertEquals(player.physics().supportingBlock, BlockPosition(0, 63, 0))
        player.testGamemode(Gamemodes.SPECTATOR)
        player.abilities = Gamemodes.SPECTATOR.rewrite(player.abilities)
        player.tick()
        assertFalse(player.physics().verticalCollision)
        assertFalse(player.physics().minorHorizontalCollision)
        assertNull(player.physics().supportingBlock)
    }

    fun `20a a collision move of another entity sets the supporting block`() {
        val session = world()
        val pig = session.registries.entityType[minecraft("pig")]!!.build(session, Vec3d(0.5, FLOOR, 0.5), EntityRotation.EMPTY, EntityData(session), null)!!.apply { init() }
        pig.physics.move(Vec3d(0.0, -0.1, 0.0))
        assertTrue(pig.physics.onGround)
        assertEquals(pig.physics.supportingBlock, BlockPosition(0, 63, 0))
    }

    fun `36 and 47 a small scale drops the liquid jump threshold`() {
        val player = world().spawn()
        assertEquals(player.physics().swimHeight, 0.4)
        player.addModifier(MinecraftAttributes.SCALE, -0.8, 0)
        assertEquals(player.physics().swimHeight, 0.0)
    }

    fun `28 over an unloaded chunk the fall stops at the dimension's minimum y`() {
        val session = createSession(0, dimension = DimensionProperties(minY = -64, height = 384))
        val above = session.spawn(y = -63.0)
        above.tick()
        assertEquals(above.physics().velocity.y, -0.098, 1.0E-6)
        val below = session.spawn(y = -100.0)
        below.tick()
        assertEquals(below.physics().velocity.y, 0.0)
    }

    fun `36 the liquid jump threshold reads the current pose's eye height`() {
        val player = world().spawn()
        player.addModifier(MinecraftAttributes.SCALE, -0.5, 0)
        assertEquals(player.physics().swimHeight, 0.4)
        player.pose = Poses.SWIMMING
        assertEquals(player.physics().swimHeight, 0.0)
    }

    fun `126 the charge counter stands still during the cooldown and climbs from below zero`() {
        val session = world()
        var cooldown = 0
        val strengths = mutableListOf<Int>()
        val camel = object : Camel(session, session.registries.entityType[minecraft("camel")]!!, EntityData(session), Vec3d(0.5, FLOOR, 0.5), EntityRotation.EMPTY) {
            override val isSaddled get() = true
            override val canJump get() = true
            override val jumpCooldown get() = cooldown
            override fun onPlayerJump(strength: Int) {
                strengths += strength
            }
        }.apply { init() }
        val player = session.spawn()
        player.attachment.vehicle = camel
        fun ride(jump: Boolean, scale: Float) {
            player.input = PlayerMovementInput(jump = jump)
            player.tickRiding()
            assertEquals(player.physics().jumpRidingScale, scale, 1.0E-6f)
        }
        fun cooldown() {
            cooldown = 5
            for (tick in 0 until 12) ride(true, 0.0f)
            cooldown = 0
        }

        for (scale in floatArrayOf(0.0f, 0.1f, 0.2f)) ride(true, scale)
        ride(false, 0.2f)
        cooldown()
        for (scale in floatArrayOf(-0.8f, -0.6f, -0.4f, -0.2f, 0.0f, 0.1f, 0.2f)) ride(true, scale)
        ride(false, 0.2f)
        cooldown()
        ride(true, -0.8f)
        ride(false, -0.8f)
        for (tick in 0 until 9) ride(false, -0.8f)
        ride(false, 0.0f)

        assertEquals(strengths, listOf(20, 20, -80))
        assertEquals(session.packets().filterIsInstance<EntityActionC2SP>().filter { it.action == EntityActionC2SP.EntityActions.START_JUMPING_WITH_HORSE }.map { it.parameter }, strengths)
    }

    fun `133 the auto jump option is read only while the camera is the player`() {
        val player = world().spawn()
        player.testGamemode(Gamemodes.SPECTATOR)
        val controls = player.session.profiles.controls
        try {
            controls.autoJump = false
            player.tick(1)
            player.session.camera.entity = LocalPlayerEntity(player.session.account, player.session, SignatureKeyManagement(player.session, player.session.account))
            controls.autoJump = true
            player.tick(1)
            assertTrue(player.session.camera.entity !== player)
            assertFalse(player.physics().autoJump)
            player.session.camera.entity = player
            player.tick(1)
            assertTrue(player.physics().autoJump)
        } finally {
            controls.autoJump = false
        }
    }

    fun `102 death keeps the pose and box and removes the player at death time 20`() {
        val player = world().spawn()
        player.attributes.getOrCreate(MinecraftAttributes.SCALE).base = 2.0
        val dimensions = player.dimensions
        player.applySetHealth(0.0f, 20, 0.0f)
        assertTrue(player.isDeadOrDying)
        assertEquals(player.pose, Poses.STANDING)
        assertEquals(player.dimensions, dimensions)
        player.tick(19)
        assertEquals(player.deathTime, 19)
        assertFalse(player.removed)
        player.tick()
        assertEquals(player.deathTime, 20)
        assertTrue(player.removed)
    }

    fun `102 a dead player leaves the dying pose with its next tick`() {
        val player = world().spawn()
        player.attributes.getOrCreate(MinecraftAttributes.SCALE).base = 2.0
        val dimensions = player.dimensions
        player.healthCondition = player.healthCondition.copy(hp = 0.0f)
        player.pose = Poses.DYING
        assertEquals(player.dimensions.x, 0.2f)
        player.tick()
        assertEquals(player.deathTime, 1)
        assertEquals(player.pose, Poses.STANDING)
        assertEquals(player.dimensions, dimensions)
    }

    fun `a dead player still follows the pose rules`() {
        val player = world().spawn()
        player.applySetHealth(0.0f, 20, 0.0f)
        player.input = PlayerMovementInput(sneak = true)
        player.tick(2)
        assertEquals(player.pose, Poses.SNEAKING)
        assertEquals(player.eyeHeight, 1.27f)
    }

    fun `the dying pose of a server stays where not even swimming fits`() {
        val player = world().apply { this[0, 64, 0] = IT.BLOCK_1 }.spawn()
        player.data[Entity.POSE_DATA] = Poses.DYING
        player.refreshDimensions()
        player.tick()
        assertEquals(player.pose, Poses.DYING)
    }

    fun `102 spawn preparation clears the dying pose`() {
        val session = world()
        val player = session.spawn()
        player.attributes.getOrCreate(MinecraftAttributes.SCALE).base = 2.0
        val width = player.dimensions.x
        val height = player.dimensions.y
        player.applySetHealth(0.0f, 20, 0.0f)
        player.pose = Poses.DYING
        assertEquals(player.dimensions.x, 0.2f)
        assertEquals(player.dimensions.y, 0.2f)
        session::util.forceSet(SessionUtil(session))
        session.util.prepareSpawn()
        assertEquals(player.pose, Poses.STANDING)
        assertFalse(player.dead)
        assertEquals(player.dimensions.x, width)
        assertEquals(player.dimensions.y, height)
    }

    private fun cow(session: PlaySession): Entity {
        val cow = session.registries.entityType[minecraft("cow")]!!.build(session, Vec3d(4.5, FLOOR, 4.5), EntityRotation.EMPTY, null, UUID(0, 9))!!
        cow.init()
        session.world.entities.add(900, UUID(0, 9), cow)
        return cow
    }

    fun `a survival player keeps the last input while the camera is a cow`() {
        val session = world()
        val player = session.spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true, input = PlayerMovementInput(forward = true))
        player.tick()
        assertEquals(player.physics().input.forwards, 0.98f)
        session.camera.set(cow(session))
        player.input = PlayerMovementInput()
        player.tick()
        assertEquals(player.physics().input.forwards, 0.9604f, 1.0E-6f)
        player.tick(9)
        assertEquals(player.physics().input.forwards, 0.8007f, 1.0E-4f)
        assertTrue(player.physics.position.z > 1.0)
    }

    fun `a jump held at the switch goes on until the player is immobile`() {
        val session = world()
        val player = session.spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true, input = PlayerMovementInput(jump = true))
        player.tick()
        session.camera.set(cow(session))
        player.input = PlayerMovementInput()
        var jumps = 0
        repeat(60) {
            val before = player.physics.velocity.y
            player.tick()
            if (player.physics.velocity.y > before + 0.2) jumps++
        }
        assertTrue(jumps >= 3, "$jumps jumps")
        player.healthCondition = HealthCondition(hp = 0.0f)
        player.tick()
        assertFalse(player.physics().input.jumping)
    }

    fun `auto jump needs the camera on the player`() {
        val session = world()
        val player = session.spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true)
        player.tick()
        session.camera.set(cow(session))
        player.physics().autoJumpRequest = true
        player.tick()
        assertFalse(player.physics().input.jumping)
        player.ground(true)
        session.camera.set(player)
        player.physics().autoJumpRequest = true
        player.tick()
        assertTrue(player.physics().input.jumping)
    }

    fun `no movement packets on foot and no hand lag while the camera is a cow`() {
        val session = world()
        val player = session.spawn(velocity = Vec3d(0.0, -0.0784, 0.0), onGround = true, yaw = 40.0f)
        player.tick(2)
        val hands = player.hands
        val lag = listOf(hands.armYaw0, hands.armYaw, hands.armPitch0, hands.armPitch)
        assertTrue(hands.armYaw0 != hands.armYaw)
        session.camera.set(cow(session))
        session.packets()
        repeat(100) {
            player.forceRotate(EntityRotation(it.toFloat(), 5.0f))
            player.tick()
        }
        assertEquals(session.packets(), emptyList<Any>())
        assertEquals(listOf(hands.armYaw0, hands.armYaw, hands.armPitch0, hands.armPitch), lag)
    }

    fun `the rotation of a teleport is sent again by the next movement send`() {
        val session = world()
        val player = session.spawn(yaw = 0.0f)
        player.tick(2)
        fun teleport(yaw: Float, flags: Int) = PositionRotationS2CP(PlayInByteBuffer(PlayOutByteBuffer(session).apply {
            writeVarInt(3)
            repeat(2) { writeVec3d(if (it == 0) Vec3d(0.5, FLOOR, 0.5) else Vec3d.EMPTY) }
            writeFloat(yaw)
            writeFloat(0.0f)
            writeInt(flags)
        }.toArray(), session)).handle(session)
        fun rotations() = session.packets().mapNotNull { (it as? RotationC2SP)?.rotation ?: (it as? PositionRotationC2SP)?.rotation }
        session.packets()

        teleport(90.0f, 0)
        assertEquals(session.packets().filterIsInstance<ConfirmTeleportC2SP>().single().rotation.yaw, 90.0f)
        player.tick(1)
        assertEquals(rotations().map { it.yaw }, listOf(90.0f))
        player.tick(1)
        assertEquals(rotations(), emptyList<Any>())

        player.forceRotate(EntityRotation(100.0f, 0.0f))
        teleport(5.0f, PositionRotationS2CP.RELATIVE_YAW)
        assertEquals(session.packets().filterIsInstance<ConfirmTeleportC2SP>().single().rotation.yaw, 105.0f)
        player.forceRotate(EntityRotation(110.0f, 0.0f))
        player.tick(1)
        assertEquals(rotations().map { it.yaw }, listOf(110.0f))
    }

    /** A player hovering in a space [height] blocks high. */
    private fun low(height: Double, pose: Poses): LocalPlayerEntity {
        val session = world()
        session.world.fill(BlockPosition(-3, 68, -3), BlockPosition(3, 70, 3), IT.BLOCK_1)
        val player = session.spawn(y = 68.0 - height)
        player.abilities = player.abilities.copy(allowFly = true, flying = true)
        player.pose = pose
        return player
    }

    fun `the pose fits the space at the end of the tick`() {
        for ((height, pose) in listOf(1.8 to Poses.STANDING, 1.5 to Poses.SNEAKING, 1.0 to Poses.SWIMMING, 0.5 to Poses.SWIMMING)) {
            val player = low(height, Poses.SWIMMING)
            player.tick()
            assertEquals(player.pose, pose, "space of $height")
        }
        val stuck = low(0.5, Poses.SNEAKING)
        stuck.tick()
        assertEquals(stuck.pose, Poses.SNEAKING)
    }

    fun `gliding into a low place lies down when the flag is cleared`() {
        val player = low(1.0, Poses.ELYTRA_FLYING)
        player.isFlyingWithElytra = false
        assertTrue(player.physics().isVisuallyCrawling)
        player.tick()
        assertEquals(player.swimAmount, 0.09f, 1.0E-6f)
        assertEquals(player.pose, Poses.SWIMMING)

        val free = low(3.0, Poses.ELYTRA_FLYING)
        free.tick()
        assertEquals(free.swimAmount, 0.09f, 1.0E-6f)
        assertEquals(free.pose, Poses.STANDING)
        free.tick()
        assertEquals(free.swimAmount, 0.0f)
    }

    fun `a pose from the server lasts until the end of the next tick`() {
        val player = low(3.0, Poses.STANDING)
        player.data[Entity.POSE_DATA] = Poses.SWIMMING
        assertEquals(player.pose, Poses.SWIMMING)
        player.tick()
        assertEquals(player.pose, Poses.STANDING)
    }
}
