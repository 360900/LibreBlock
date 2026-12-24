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

package org.libreblock.data.physics.spec

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.chat.ChatTextPositions
import org.libreblock.data.chat.type.DefaultMessageTypes
import org.libreblock.data.direction.Directions
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.HorseMenu
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Cushion
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.Mob
import org.libreblock.data.entities.entities.TamableAnimal
import org.libreblock.data.entities.entities.animal.HappyGhast
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.entities.entities.animal.Strider
import org.libreblock.data.entities.entities.animal.horse.AbstractHorse
import org.libreblock.data.entities.entities.animal.horse.Camel
import org.libreblock.data.entities.entities.animal.horse.Horse
import org.libreblock.data.entities.entities.animal.horse.Llama
import org.libreblock.data.entities.entities.animal.horse.SkeletonHorse
import org.libreblock.data.entities.entities.animal.water.Nautilus
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.properties.riding.VehicleEquipment
import org.libreblock.data.entities.entities.vehicle.AbstractMinecart
import org.libreblock.data.entities.entities.vehicle.Minecart
import org.libreblock.data.entities.interpolation.InterpolationPath
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.data.entities.entities.vehicle.boat.ChestBoat
import org.libreblock.data.physics.spec.MovementSpecUtil.FLOOR
import org.libreblock.data.physics.spec.MovementSpecUtil.packets
import org.libreblock.data.physics.spec.MovementSpecUtil.set
import org.libreblock.data.physics.spec.MovementSpecUtil.spawn
import org.libreblock.data.physics.spec.MovementSpecUtil.state
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.Shapes
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.pvp.CobwebBlock
import org.libreblock.data.registries.chat.ChatMessageType
import org.libreblock.data.registries.chat.ChatParameter
import org.libreblock.data.registries.chat.TypeProperties
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.misc.event.world.LevelEventTestUtil
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.time.WorldTime
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.input.interaction.InteractionUtil.canInteract
import org.libreblock.modding.event.events.chat.ChatMessageEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.physics.entities.living.LivingEntityPhysics
import org.libreblock.physics.entities.vehicle.boat.BoatPhysics
import org.libreblock.physics.input.MovementInput
import org.libreblock.physics.parts.climbing.ClimbingPhysics.isClimbing
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.gui.rendering.particle.ParticleTestUtil
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ParticleStatuses
import org.libreblock.protocol.packets.c2s.play.entity.EntityActionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.vehicle.MoveVehicleC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.vehicle.SteerBoatC2SP
import org.libreblock.protocol.packets.s2c.play.container.OpenEntityContainerS2CP
import org.libreblock.protocol.packets.s2c.play.entity.EntityEventS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.MoveMinecartAlongTrackS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.MoveVehicleS2CP
import org.libreblock.protocol.packets.s2c.play.entity.passenger.EntityPassengerS2CP
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.Random
import java.util.UUID

@Test(groups = ["physics"], dependsOnGroups = ["block"])
class VehiclesSpecIT {

    private fun world(floor: Boolean = true): PlaySession {
        val session = org.libreblock.protocol.network.session.play.SessionTestUtil.createSession(2)
        session.registries.parent = CreativeTestUtil.vanilla
        if (floor) session.world.fill(BlockPosition(-32, 63, -32), BlockPosition(47, 63, 47), session.state("stone"))
        return session
    }

    private fun PlaySession.spawnEntity(name: String, pos: Vec3d = Vec3d(0.0, FLOOR, 0.0), yaw: Float = 0.0f, pitch: Float = 0.0f, id: Int = 100): Entity {
        val type = registries.entityType[minecraft(name)]!!
        val entity = type.build(this, pos, EntityRotation(yaw, pitch), EntityData(this), null)!!
        entity.init()
        world.entities.add(id, null, entity)
        entity._id = id
        return entity
    }

    private fun dummyItem(id: org.libreblock.data.registries.identified.ResourceLocation): Item = object : Item(id) {}

    private fun PlaySession.saddleStack(allowedEntities: Codecs.IdSet? = null): ItemStack {
        val item = registries.item[minecraft("saddle")] ?: dummyItem(minecraft("saddle"))
        val components = if (allowedEntities != null) {
            ItemComponents(added = mapOf(VehicleEquipment.EQUIPPABLE to mapOf("slot" to VehicleEquipment.EQUIPPABLE_SLOT_SADDLE, "allowed_entities" to allowedEntities)))
        } else {
            ItemComponents.EMPTY
        }
        return ItemStack(item, components = components)
    }

    private fun PlaySession.harnessStack(): ItemStack {
        val item = registries.item[minecraft("blue_harness")] ?: dummyItem(minecraft("blue_harness"))
        return ItemStack(item)
    }

    private fun PlaySession.itemStack(name: String): ItemStack {
        val item = registries.item[minecraft(name)] ?: dummyItem(minecraft(name))
        return ItemStack(item)
    }

    private fun PlaySession.packetBuf(write: PlayOutByteBuffer.() -> Unit): PlayInByteBuffer {
        val out = PlayOutByteBuffer(this)
        out.write()
        return PlayInByteBuffer(out.toArray(), this)
    }

    private fun tickVehicleAndPassengers(vehicle: Entity) {
        vehicle.forceTick()
        for (p in vehicle.attachment.passengerList) {
            p.tickRiding()
        }
    }

    private fun assertVec(actual: Vec3d, x: Double, y: Double, z: Double, tol: Double = 1.0E-5) {
        assertEquals(actual.x, x, tol, "x of $actual")
        assertEquals(actual.y, y, tol, "y of $actual")
        assertEquals(actual.z, z, tol, "z of $actual")
    }

    private fun PlaySession.spawnRemotePlayer(id: Int = 200): RemotePlayerEntity {
        val type = registries.entityType[minecraft("player")]!!
        val p = RemotePlayerEntity(this, type, EntityData(this), Vec3d.EMPTY, EntityRotation.EMPTY, PlayerAdditional("p$id"))
        p.init()
        world.entities.add(id, null, p)
        p._id = id
        return p
    }

    fun `1 boat on blue ice forward 2 ticks`() {
        val session = world(floor = false)
        session.world.fill(BlockPosition(-10, 63, -10), BlockPosition(10, 63, 10), session.state("blue_ice"))
        val player = session.spawn(0.0, 64.0, 0.0)
        val boat = session.spawnEntity("oak_boat", Vec3d(0.0, 64.0, 0.0)) as Boat
        player.attachment.vehicle = boat
        boat.input = PlayerMovementInput(forward = true)
        player.input = PlayerMovementInput(forward = true)

        boat.forceTick()
        assertEquals(boat.physics().velocity.z, 0.04, 1.0E-6)
        boat.forceTick()
        assertEquals(boat.physics().velocity.z, 0.04 * 0.989 + 0.04, 1.0E-5)
    }

    fun `2 boat in still water right key only`() {
        val session = world(floor = false)
        session.world.fill(BlockPosition(-5, 62, -5), BlockPosition(5, 63, 5), session.state("water"))
        val player = session.spawn(0.0, 63.5, 0.0)
        val boat = session.spawnEntity("oak_boat", Vec3d(0.0, 63.5, 0.0)) as Boat
        boat.physics().location = Boat.BoatLocations.WATER
        player.attachment.vehicle = boat
        boat.input = PlayerMovementInput(right = true)
        session.packets()

        boat.forceTick()

        assertEquals(boat.physics().deltaRotation, 1.0f, 1.0E-6f)
        assertEquals(boat.physics().rotation.yaw, 1.0f, 1.0E-6f)
        assertEquals(boat.physics().velocity.x, -0.00008724, 1.0E-7)
        assertEquals(boat.physics().velocity.y, 0.001909, 1.0E-5)
        assertEquals(boat.physics().velocity.z, 0.0049992, 1.0E-6)

        val steer = session.packets().filterIsInstance<SteerBoatC2SP>().single()
        assertTrue(steer.leftPaddle)
        assertFalse(steer.rightPaddle)
    }

    fun `boat in still water below y 0 floats like above it`() {
        val session = org.libreblock.protocol.network.session.play.SessionTestUtil.createSession(2, dimension = DimensionProperties(minY = -64, height = 384))
        session.registries.parent = CreativeTestUtil.vanilla
        session.world.fill(BlockPosition(-5, -62, -5), BlockPosition(5, -61, 5), session.state("water"))
        val player = session.spawn(0.0, -60.5, 0.0)
        val boat = session.spawnEntity("oak_boat", Vec3d(0.0, -60.5, 0.0)) as Boat
        boat.physics().location = Boat.BoatLocations.WATER
        player.attachment.vehicle = boat
        boat.input = PlayerMovementInput(right = true)

        boat.forceTick()

        assertEquals(boat.physics().location, Boat.BoatLocations.WATER)
        assertEquals(boat.physics().waterLevel, -61.0 + 0.8888889f, 1.0E-9)
        assertEquals(boat.physics().velocity.y, 0.001909, 1.0E-5)
    }

    fun `3 boat paddle animation and sound timing over 4 ticks`() {
        val session = world(floor = false)
        session.world.fill(BlockPosition(-5, 63, -5), BlockPosition(5, 63, 5), session.state("water"))
        val player = session.spawn(0.0, 63.5, 0.0)
        val boat = session.spawnEntity("oak_boat", Vec3d(0.0, 63.5, 0.0)) as Boat
        val remote = session.spawnRemotePlayer()
        remote.attachment.vehicle = boat // non-local player controlling so boat doesn't overwrite paddle flags
        boat.setPaddleState(left = true, right = false)
        boat.physics().location = Boat.BoatLocations.WATER

        val triggers = mutableListOf<Int>()
        boat.physics().onPaddleSoundTrigger = { sound, _, _ ->
            assertEquals(sound, BoatPhysics.PADDLE_WATER_SOUND)
            triggers += boat.age
        }

        boat.forceTick() // tick 1: 0 -> pi/8, fails
        assertEquals(triggers, emptyList<Int>())
        assertEquals(boat.paddlePhases[0], 0.3926991f, 1.0E-6f)

        boat.forceTick() // tick 2: pi/8 -> pi/4, passes
        assertEquals(triggers, listOf(2))
        assertEquals(boat.paddlePhases[0], 0.7853982f, 1.0E-6f)

        boat.forceTick() // tick 3: pi/4 -> 3pi/8, passes again
        assertEquals(triggers, listOf(2, 3))

        boat.forceTick() // tick 4: 3pi/8 -> pi/2, fails
        assertEquals(triggers, listOf(2, 3))
    }

    fun `4 boat bubble column wobble multiplier and angle`() {
        val session = world()
        val boat = session.spawnEntity("oak_boat", Vec3d(0.0, 64.0, 0.0)) as Boat
        boat.data[Boat.SPLASH_TIMER_DATA] = 60

        boat.forceTick()

        assertEquals(boat.age, 1)
        assertEquals(boat.bubbleMultiplier, 0.05f, 1.0E-6f)
        assertEquals(boat.bubbleAngle, 0.239713f, 1.0E-5f)
    }

    fun `5 boat entity events 71 and 72`() {
        val session = world()
        val player = session.spawn()
        val boat = session.spawnEntity("oak_boat", Vec3d(0.0, 64.0, 0.0), id = 50) as Boat
        player.attachment.vehicle = boat
        boat.physics().velocity.put(Vec3d(0.1, 0.2, 0.0))

        EntityEventS2CP(session.packetBuf { writeInt(50); writeByte(71) }).handle(session)
        assertVec(boat.physics().velocity.unsafe, 0.1, -0.5, 0.0, 1.0E-6)

        EntityEventS2CP(session.packetBuf { writeInt(50); writeByte(72) }).handle(session)
        assertVec(boat.physics().velocity.unsafe, 0.1, 0.6, 0.0, 1.0E-6)
    }

    fun `6 boat fluid shielding clips passenger fluid box`() {
        val session = world(floor = false)
        // Water at y 62 (surface 62 + 8/9 = 62.8889 < 63.5625)
        session.world.fill(BlockPosition(-2, 62, -2), BlockPosition(2, 62, 2), session.state("water"))
        val boat = session.spawnEntity("oak_boat", Vec3d(0.5, 63.0, 0.5)) as Boat
        boat.physics().location = Boat.BoatLocations.LAND
        val player = session.spawn(0.5, 62.5875, 0.5)
        player.attachment.vehicle = boat

        player.physics().submersion.tick()
        assertFalse(player.physics().inWater)

        // Now add water at y 63 (surface 63 + 8/9 = 63.8889 >= 63.5625)
        session.world.fill(BlockPosition(-2, 63, -2), BlockPosition(2, 63, 2), session.state("water"))
        player.physics().submersion.tick()
        assertTrue(player.physics().inWater)
    }

    /** The clip follows the boat's own eye, not its water location state. */
    fun `boat fluid shielding follows the boat's eye`() {
        val session = world(floor = false)
        session.world.fill(BlockPosition(-2, 62, -2), BlockPosition(2, 62, 2), session.state("water"))
        val boat = session.spawnEntity("oak_boat", Vec3d(0.5, 63.0, 0.5)) as Boat
        boat.physics().location = Boat.BoatLocations.SUBMERGED
        boat.physics.submersion.tick()
        assertNull(boat.physics.submersion.eye)
        val player = session.spawn(0.5, 62.5875, 0.5)
        player.attachment.vehicle = boat

        player.physics().submersion.tick()
        assertFalse(player.physics().inWater)
    }

    fun `7 chest boat passenger placement at yaw 90`() {
        val session = world()
        val player = session.spawn()
        val boat = session.spawnEntity("oak_chest_boat", Vec3d(10.0, 64.0, 20.0), yaw = 90.0f) as ChestBoat
        player.attachment.vehicle = boat

        boat.physics().updatePassengerPosition(player.physics())
        assertVec(player.physics().position, 9.85, 63.5875, 20.0, 1.0E-7)
    }

    fun `8 bamboo raft two passengers placement`() {
        val session = world()
        val p0 = session.spawn()
        val p1 = session.spawnRemotePlayer()
        val raft = session.spawnEntity("bamboo_raft", Vec3d(10.0, 64.0, 20.0), yaw = 0.0f) as Boat
        p0.attachment.vehicle = raft
        p1.attachment.vehicle = raft

        raft.physics().updatePassengerPosition(p0.physics())
        raft.physics().updatePassengerPosition(p1.physics())
        assertVec(p0.physics().position, 10.0, 63.9, 20.2, 1.0E-7)
        assertVec(p1.physics().position, 10.0, 63.9, 19.4, 1.0E-7)
    }

    fun `9 boat passenger yaw clamp shifts old yaw`() {
        val session = world()
        val player = session.spawn(yaw = 120.0f)
        player.physics().oldRotation = EntityRotation(120.0f, 0.0f)
        val boat = session.spawnEntity("oak_boat", Vec3d(0.0, 64.0, 0.0), yaw = 0.0f) as Boat
        player.attachment.vehicle = boat

        boat.clampView(player)
        assertEquals(player.physics().rotation.yaw, 105.0f, 1.0E-6f)
        assertEquals(player.physics().oldRotation.yaw, 105.0f, 1.0E-6f)
    }

    private fun PlaySession.sendMinecartSteps(entityId: Int, vararg steps: AbstractMinecart.TrackStep) {
        val packet = MoveMinecartAlongTrackS2CP(packetBuf {
            writeVarInt(entityId)
            writeVarInt(steps.size)
            for (s in steps) {
                writeVec3d(s.position)
                writeVec3d(s.velocity)
                writeByte((s.yaw * 256.0f / 360.0f).toInt().toByte())
                writeByte((s.pitch * 256.0f / 360.0f).toInt().toByte())
                writeFloat(s.weight)
            }
        })
        packet.handle(this)
    }

    fun `10 experimental minecart 2-step weighted interpolation over 3 ticks`() {
        val session = world()
        session.features = setOf(MINECART_IMPROVEMENTS)
        val cart = session.spawnEntity("minecart", Vec3d(0.0, 64.0, 0.0), id = 60) as Minecart

        session.sendMinecartSteps(
            60,
            AbstractMinecart.TrackStep(Vec3d(1.0, 64.0, 0.0), Vec3d.EMPTY, 0.0f, 0.0f, 1.0f),
            AbstractMinecart.TrackStep(Vec3d(3.0, 64.0, 0.0), Vec3d.EMPTY, 0.0f, 0.0f, 2.0f),
        )

        cart.forceTick()
        assertEquals(cart.trackWeight, 3.0)
        assertEquals(cart.lerpDelay, 3)
        assertVec(cart.physics().position, 1.0 + Math.pow(2.0, -25.0), 64.0, 0.0, 1.0E-7)

        cart.forceTick()
        assertEquals(cart.physics().position.x, 2.0)
        assertEquals(cart.physics().position.y, 64.0)
        assertEquals(cart.physics().position.z, 0.0)

        cart.forceTick()
        assertEquals(cart.physics().position.x, 3.0)
        assertEquals(cart.physics().position.y, 64.0)
        assertEquals(cart.physics().position.z, 0.0)
    }

    fun `11 experimental minecart zero weight snaps immediately`() {
        val session = world()
        session.features = setOf(MINECART_IMPROVEMENTS)
        val cart = session.spawnEntity("minecart", Vec3d(0.0, 64.0, 0.0), id = 61) as Minecart

        session.sendMinecartSteps(61, AbstractMinecart.TrackStep(Vec3d(5.0, 64.0, 0.0), Vec3d.EMPTY, 0.0f, 0.0f, 0.0f))
        cart.forceTick()

        assertEquals(cart.lerpDelay, 0)
        assertVec(cart.physics().position, 5.0, 64.0, 0.0, 0.0)
    }

    fun `12 experimental rideable minecart rotate-with-minecart`() {
        val session = world()
        session.features = setOf(MINECART_IMPROVEMENTS)
        val player = session.spawn(yaw = 0.0f)
        player.rotateWithMinecart = true
        val cart = session.spawnEntity("minecart", Vec3d(0.0, 64.0, 0.0), yaw = 0.0f, id = 62) as Minecart
        player.attachment.vehicle = cart

        session.sendMinecartSteps(62, AbstractMinecart.TrackStep(Vec3d(0.5, 64.0, 0.0), Vec3d.EMPTY, 90.0f, 0.0f, 0.0f))
        tickVehicleAndPassengers(cart)

        assertEquals(cart.rotationOffset, 90.0f, 1.0E-5f)
        assertEquals(cart.playerRotationOffset, 45.0f, 1.0E-5f)
        assertEquals(player.physics().rotation.yaw, -45.0f, 1.0E-5f)
    }

    private fun PlaySession.railState(shape: Shapes): BlockState {
        val rail = registries.block[minecraft("rail")]!!
        return rail.states.withProperties(BlockProperties.RAILS_SHAPE to shape)
    }

    fun `13 standard minecart ascending east rail projection`() {
        val session = world()
        session[0, 64, 0] = session.railState(Shapes.ASCENDING_EAST)
        val cart = session.spawnEntity("minecart", Vec3d(0.5, 64.5, 0.5)) as Minecart

        val projected = cart.physics().getPos(0.5, 64.5, 0.5)
        assertNotNull(projected)
        assertVec(projected!!, 0.5, 64.5625, 0.5, 1.0E-6)
    }

    fun `14 adult horse rearing rider placement`() {
        val session = world()
        val player = session.spawn()
        val horse = session.spawnEntity("horse", Vec3d(0.0, 64.0, 0.0), yaw = 0.0f) as Horse
        horse.oldStand = 0.5f
        player.attachment.vehicle = horse

        horse.physics().updatePassengerPosition(player.physics())
        assertVec(player.physics().position, 0.0, 64.91875, -0.35, 1.0E-6)
    }

    fun `15 saddled camel sprint bonus and dash`() {
        val session = world()
        val player = session.spawn(yaw = 0.0f, pitch = 0.0f)
        val camel = session.spawnEntity("camel", Vec3d(0.0, 64.0, 0.0), yaw = 0.0f, pitch = 0.0f) as Camel
        camel.equipment[EquipmentSlots.SADDLE] = session.saddleStack()
        camel.attributes.getOrCreate(MinecraftAttributes.MOVEMENT_SPEED).base = 0.09
        camel.attributes.getOrCreate(MinecraftAttributes.HORSE_JUMP_STRENGTH).base = 0.42
        camel.lastPoseTick = 0L
        session.world.time = WorldTime(age = 100L)
        camel.physics().onGround = true
        player.attachment.vehicle = camel
        player.isSprinting = true

        assertEquals(camel.physics().getRiddenSpeed(player), 0.19f, 1.0E-6f)

        camel.onPlayerJump(90)
        // Execute dash directly via tick travel
        camel.physics().velocity.clear()
        camel.physics().onGround = true
        camel.physics().travel(org.libreblock.physics.input.MovementInput())

        assertEquals(camel.dashCooldown, 55)
        assertTrue(camel.dashing)
        // During travel, dash adds (0, 0.59997, 1.999998) before move+drag; verify horizontal/vertical impulse & post-cooldown speed
        assertEquals(camel.physics().getRiddenSpeed(player), 0.09f, 1.0E-6f)

        // Verify exact dash impulse vector directly with zero pre-velocity
        val camel2 = session.spawnEntity("camel", Vec3d(0.0, 64.0, 0.0), yaw = 0.0f, pitch = 0.0f, id = 105) as Camel
        camel2.equipment[EquipmentSlots.SADDLE] = session.saddleStack()
        camel2.attributes.getOrCreate(MinecraftAttributes.MOVEMENT_SPEED).base = 0.09
        camel2.attributes.getOrCreate(MinecraftAttributes.HORSE_JUMP_STRENGTH).base = 0.42
        camel2.lastPoseTick = 0L
        camel2.physics().onGround = true
        camel2.physics().velocity.clear()
        val method = camel2.physics()::class.java.getDeclaredMethod("executeJump", Float::class.javaPrimitiveType, Float::class.javaPrimitiveType)
        method.isAccessible = true
        method.invoke(camel2.physics(), 1.0f, 0.0f)
        assertVec(camel2.physics().velocity.unsafe, 0.0, 0.59997, 1.999998, 1.0E-5)
    }

    fun `16 adult camel fully sitting passenger placement`() {
        val session = world()
        session.world.time = WorldTime(age = 200L)
        val player = session.spawn()
        val camel = session.spawnEntity("camel", Vec3d(0.0, 64.0, 0.0), yaw = 0.0f) as Camel
        camel.lastPoseTick = -100L // elapsed 100 >= 40 -> fully sitting
        camel.data[Entity.POSE_DATA] = Poses.SITTING
        player.attachment.vehicle = camel

        camel.physics().updatePassengerPosition(player.physics())
        assertVec(player.physics().position, 0.0, 64.1700001, 0.5, 1.0E-6)
    }

    fun `17 saddled pig unboosted vs boosted speed`() {
        val session = world()
        val player = session.spawn()
        val pig = session.spawnEntity("pig", Vec3d(0.0, 64.0, 0.0)) as Pig
        pig.equipment[EquipmentSlots.SADDLE] = session.saddleStack()
        pig.attributes.getOrCreate(MinecraftAttributes.MOVEMENT_SPEED).base = 0.25
        player.items.inventory[EquipmentSlots.MAIN_HAND] = session.itemStack("carrot_on_a_stick")
        player.attachment.vehicle = pig

        assertEquals(pig.primaryPassenger, player)
        assertEquals((pig.physics() as org.libreblock.physics.entities.living.animal.PigPhysics).getRiddenSpeed(), 0.05625f, 1.0E-7f)

        pig.data[Pig.BOOST_TIME_DATA] = 200
        pig.steering.boostTime = 100
        assertEquals(pig.steering.boostFactor(), 2.15, 1.0E-6)
        assertEquals((pig.physics() as org.libreblock.physics.entities.living.animal.PigPhysics).getRiddenSpeed(), 0.1209375f, 1.0E-7f)
    }

    fun `18 saddled strider warm vs cold speed`() {
        val session = world(floor = false)
        session.world.fill(BlockPosition(-5, 63, -5), BlockPosition(5, 63, 5), session.state("lava"))
        session.tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(mapOf(minecraft("strider_warm_blocks") to Tag<RegistryItem>(setOf(session.registries.block[minecraft("lava")]!!))))))
        val player = session.spawn()
        val strider = session.spawnEntity("strider", Vec3d(0.5, 64.0, 0.5)) as Strider
        strider.equipment[EquipmentSlots.SADDLE] = session.saddleStack()
        strider.attributes.getOrCreate(MinecraftAttributes.MOVEMENT_SPEED).base = 0.175
        player.items.inventory[EquipmentSlots.MAIN_HAND] = session.itemStack("warped_fungus_on_a_stick")
        player.attachment.vehicle = strider

        strider.updateWarmState()
        assertFalse(strider.isSuffocating)
        assertEquals(strider.physics().getRiddenSpeed(), 0.09625f, 1.0E-6f)

        // Move onto stone -> cold
        session.world.fill(BlockPosition(-5, 63, -5), BlockPosition(5, 63, 5), session.state("stone"))
        strider.updateWarmState()
        assertTrue(strider.isSuffocating)
        assertEquals(strider.attributes[MinecraftAttributes.MOVEMENT_SPEED], 0.1155, 1.0E-6)
        assertEquals(strider.physics().getRiddenSpeed(), 0.040425f, 1.0E-6f)
    }

    fun `19 adult harnessed happy ghast ridden input rotation and speed`() {
        val session = world(floor = false)
        val player = session.spawn(yaw = 90.0f, pitch = -30.0f)
        player.physics().input.forwards = 0.98f
        player.physics().input.sideways = 0.0f
        player.physics().input.jumping = true

        val ghast = session.spawnEntity("happy_ghast", Vec3d(0.0, 100.0, 0.0), yaw = 0.0f) as HappyGhast
        ghast.equipment[EquipmentSlots.BODY] = session.harnessStack()
        ghast.attributes.getOrCreate(MinecraftAttributes.FLYING_SPEED).base = 0.05
        ghast.staysStill = false
        player.attachment.vehicle = ghast

        assertEquals(ghast.primaryPassenger, player)
        val riddenInput = ghast.physics().computeRiddenInput(player)
        assertVec(riddenInput, 0.0, 0.1949946, 0.1688781, 1.0E-6)
        assertEquals(ghast.physics().getFlyingTravelSpeed(), 0.083333336f, 1.0E-7f)

        ghast.physics().travel(org.libreblock.physics.input.MovementInput())
        assertEquals(ghast.physics().rotation.yaw, 7.2f, 1.0E-5f)
        assertEquals(ghast.physics().rotation.pitch, -15.0f, 1.0E-5f)
    }

    fun `20 adult happy ghast 4 seats placement`() {
        val session = world(floor = false)
        val ghast = session.spawnEntity("happy_ghast", Vec3d(0.0, 100.0, 0.0), yaw = 0.0f) as HappyGhast
        val players = listOf(session.spawn(), session.spawnRemotePlayer(201), session.spawnRemotePlayer(202), session.spawnRemotePlayer(203))
        for (p in players) p.attachment.vehicle = ghast

        for (p in players) ghast.physics().updatePassengerPosition(p.physics())
        assertVec(players[0].physics().position, 0.0, 103.4, 1.7, 1.0E-6)
        assertVec(players[1].physics().position, -1.7, 103.4, 0.0, 1.0E-6)
        assertVec(players[2].physics().position, 0.0, 103.4, -1.7, 1.0E-6)
        assertVec(players[3].physics().position, 1.7, 103.4, 0.0, 1.0E-6)
    }

    fun `21 saddled nautilus swim tick and dash in water and on land`() {
        val session = world(floor = false)
        session.world.fill(BlockPosition(-5, 60, -5), BlockPosition(5, 68, 5), session.state("water"))
        val player = session.spawn(yaw = 90.0f, pitch = 0.0f)
        player.physics().input.forwards = 0.98f
        val nautilus = session.spawnEntity("nautilus", Vec3d(0.5, 64.0, 0.5), yaw = 0.0f) as Nautilus
        nautilus.data[org.libreblock.data.entities.entities.TamableAnimal::class.java.getDeclaredField("FLAGS_DATA").apply { isAccessible = true }.get(null) as org.libreblock.data.entities.data.EntityDataField] = 0x04.toByte()
        nautilus.equipment[EquipmentSlots.SADDLE] = session.saddleStack()
        nautilus.attributes.getOrCreate(MinecraftAttributes.MOVEMENT_SPEED).base = 1.0
        player.attachment.vehicle = nautilus

        assertEquals(nautilus.primaryPassenger, player)
        nautilus.physics().submersion.tick()
        assertTrue(nautilus.physics().inWater)
        assertEquals(nautilus.physics().getRiddenSpeed(), 0.0325f, 1.0E-6f)

        val swimInput = nautilus.physics().computeRiddenInput(player)
        assertEquals(swimInput.forwards, 1.0f, 1.0E-6f)
        assertEquals(swimInput.upwards, 0.0f, 1.0E-6f)
        assertEquals(swimInput.sideways, 0.0f, 1.0E-6f)

        nautilus.physics().travel(org.libreblock.physics.input.MovementInput())
        assertEquals(nautilus.physics().rotation.yaw, 45.0f, 1.0E-5f)

        // Now dash looking along +z (yaw 0, pitch 0)
        player.forceRotate(EntityRotation(0.0f, 0.0f))
        player.physics().input.forwards = 0.0f
        nautilus.physics().velocity.clear()
        nautilus.onPlayerJump(90)
        nautilus.physics().travel(org.libreblock.physics.input.MovementInput())
        assertEquals(nautilus.dashCooldown, 40)
        assertTrue(nautilus.isDashing)
        // velocity after 1.2 impulse + move + 0.9 water drag = 1.08
        assertEquals(nautilus.physics().velocity.z, 1.2 * 0.9, 1.0E-5)

        // On land: ridden speed 0.02, dash adds 0.5
        val landSession = world()
        val lp = landSession.spawn(yaw = 0.0f, pitch = 0.0f)
        val ln = landSession.spawnEntity("nautilus", Vec3d(0.5, 64.0, 0.5)) as Nautilus
        ln.data[org.libreblock.data.entities.entities.TamableAnimal::class.java.getDeclaredField("FLAGS_DATA").apply { isAccessible = true }.get(null) as org.libreblock.data.entities.data.EntityDataField] = 0x04.toByte()
        ln.equipment[EquipmentSlots.SADDLE] = landSession.saddleStack()
        ln.attributes.getOrCreate(MinecraftAttributes.MOVEMENT_SPEED).base = 1.0
        lp.attachment.vehicle = ln
        assertEquals(ln.physics().getRiddenSpeed(), 0.02f, 1.0E-6f)
    }

    fun `22 clientbound move_vehicle threshold and reply`() {
        val session = world()
        val player = session.spawn()
        val boat = session.spawnEntity("oak_boat", Vec3d(10.0, 64.0, 20.0)) as Boat
        player.attachment.vehicle = boat
        session.packets()

        // First: distance 0.000005 <= 0.00001f -> no snap, still replies
        MoveVehicleS2CP(session.packetBuf {
            writeVec3d(Vec3d(10.0, 64.0, 20.000005))
            writeFloat(0.0f)
            writeFloat(0.0f)
        }).handle(session)
        assertVec(boat.physics().position, 10.0, 64.0, 20.0, 0.0)
        assertEquals(session.packets().filterIsInstance<MoveVehicleC2SP>().size, 1)

        // Second: distance 0.001 > 0.00001f -> cancels interpolation, snaps, replies
        boat.moveOrInterpolate(InterpolationPath.linear(Vec3d(10.0, 64.0, 20.0)), 0.0f, 0.0f)
        assertTrue(boat.interpolator!!.interpolating)
        MoveVehicleS2CP(session.packetBuf {
            writeVec3d(Vec3d(10.0, 64.0, 20.001))
            writeFloat(0.0f)
            writeFloat(0.0f)
        }).handle(session)
        assertFalse(boat.interpolator!!.interpolating)
        assertVec(boat.physics().position, 10.0, 64.0, 20.001, 1.0E-7)
        val reply = session.packets().filterIsInstance<MoveVehicleC2SP>().single()
        assertVec(reply.position, 10.0, 64.0, 20.001, 1.0E-7)
    }

    fun `23 horse airborne acceleration uses ridden speed times 0_1`() {
        val session = world(floor = false)
        val player = session.spawn(yaw = 0.0f, pitch = 0.0f)
        player.physics().input.forwards = 0.98f
        player.physics().input.sideways = 0.0f
        val horse = session.spawnEntity("horse", Vec3d(0.0, 64.0, 0.0), yaw = 0.0f) as Horse
        horse.equipment[EquipmentSlots.SADDLE] = session.saddleStack()
        horse.attributes.getOrCreate(MinecraftAttributes.MOVEMENT_SPEED).base = 0.225
        horse.physics().onGround = false
        horse.physics().velocity.clear()
        player.attachment.vehicle = horse

        horse.physics().travel(org.libreblock.physics.input.MovementInput())
        assertEquals(horse.physics().airSpeed, 0.0225f, 1.0E-6f)
        assertEquals(horse.physics().position.z, 0.02205, 1.0E-5)
        assertEquals(horse.physics().velocity.z, 0.02205 * 0.91, 1.0E-5)
    }

    fun `24 pig airborne acceleration uses ridden speed times 0_1`() {
        val session = world(floor = false)
        val player = session.spawn(yaw = 0.0f, pitch = 0.0f)
        val pig = session.spawnEntity("pig", Vec3d(0.0, 64.0, 0.0), yaw = 0.0f) as Pig
        pig.equipment[EquipmentSlots.SADDLE] = session.saddleStack()
        pig.attributes.getOrCreate(MinecraftAttributes.MOVEMENT_SPEED).base = 0.25
        player.items.inventory[EquipmentSlots.MAIN_HAND] = session.itemStack("carrot_on_a_stick")
        pig.physics().onGround = false
        pig.physics().velocity.clear()
        player.attachment.vehicle = pig

        pig.physics().travel(org.libreblock.physics.input.MovementInput())
        assertEquals(pig.physics().airSpeed, 0.005625f, 1.0E-6f)
        assertEquals(pig.physics().position.z, 0.005625, 1.0E-5)
    }

    fun `25 camel two-passenger animal seat offset vs lone animal`() {
        val session = world()
        session.world.time = WorldTime(age = 200L)
        val camel = session.spawnEntity("camel", Vec3d(0.0, 64.0, 0.0), yaw = 0.0f) as Camel
        val player = session.spawn()
        val pig = session.spawnEntity("pig", Vec3d(0.0, 64.0, 0.0), id = 110) as Pig

        player.attachment.vehicle = camel
        pig.attachment.vehicle = camel
        assertEquals(camel.passengerAttachment(player).z, 0.5, 1.0E-6)
        assertEquals(camel.passengerAttachment(pig).z, -0.5, 1.0E-6)

        // Lone animal passenger gets +0.5 * scale
        player.attachment.vehicle = null
        assertEquals(camel.passengerAttachment(pig).z, 0.5, 1.0E-6)
    }

    fun `26 llama custom saddle control vs vanilla saddle rejection`() {
        val session = world()
        val player = session.spawn()
        player.physics().input.forwards = 0.98f
        val llama = session.spawnEntity("llama", Vec3d(0.0, 64.0, 0.0)) as Llama
        llama.attributes.getOrCreate(MinecraftAttributes.MOVEMENT_SPEED).base = 0.175
        player.attachment.vehicle = llama

        // Vanilla saddle -> rejected
        llama.equipment[EquipmentSlots.SADDLE] = session.saddleStack()
        assertNull(llama.primaryPassenger)
        assertFalse(llama.clientControlled)

        // Custom equippable allowing minecraft:llama -> accepted!
        val llamaId = session.registries.entityType.getId(llama.type)
        llama.equipment[EquipmentSlots.SADDLE] = session.saddleStack(Codecs.IdSet(null, intArrayOf(llamaId)))
        assertEquals(llama.primaryPassenger, player)
        assertTrue(llama.clientControlled)
        assertEquals(llama.physics().getRiddenSpeed(player), 0.175f, 1.0E-6f)

        llama.onPlayerJump(90)
        assertEquals(llama.physics().jumpPending, 1.0f, 1.0E-6f)
        assertFalse(llama.isRearing)
    }

    fun `27 mount_screen_open column bounds and slot counts`() {
        val session = world()
        session.spawn()
        session.spawnEntity("horse", Vec3d(0.0, 64.0, 0.0), id = 70)

        fun open(columns: Int) {
            OpenEntityContainerS2CP(session.packetBuf {
                writeVarInt(1)
                writeVarInt(columns)
                writeInt(70)
            }).handle(session)
        }

        open(5)
        val c5 = session.player.items.opened as HorseMenu
        assertEquals(c5.columns * 3, 15)
        assertEquals(c5.slots.size, 53)

        open(10910)
        val cMax = session.player.items.opened as HorseMenu
        assertEquals(cMax.slots.size, 2 + 10910 * 3 + 36)
        assertEquals(cMax.slots.size - 1, 32767)

        assertThrows(IllegalArgumentException::class.java) { open(-1) }
        assertThrows(IllegalArgumentException::class.java) { open(715827883) }
        assertThrows(IllegalArgumentException::class.java) { open(-1431655765) }
        assertThrows(IllegalArgumentException::class.java) { open(10911) }
    }

    fun `28 strider post-tick lava check runs after travel and move`() {
        val session = world(floor = false)
        session.world.fill(BlockPosition(-3, 63, -3), BlockPosition(3, 64, 3), session.state("lava"))
        val player = session.spawn()
        val strider = session.spawnEntity("strider", Vec3d(0.5, 64.2, 0.5)) as Strider
        strider.equipment[EquipmentSlots.SADDLE] = session.saddleStack()
        strider.attributes.getOrCreate(MinecraftAttributes.GRAVITY).base = 0.0
        strider.attributes.getOrCreate(MinecraftAttributes.AIR_DRAG_MODIFIER).base = 0.0
        strider.attributes.getOrCreate(MinecraftAttributes.MOVEMENT_SPEED).base = 0.0
        player.items.inventory[EquipmentSlots.MAIN_HAND] = session.itemStack("warped_fungus_on_a_stick")
        player.attachment.vehicle = strider
        strider.physics().velocity.put(Vec3d(0.0, -0.1, 0.0))

        strider.forceTick()

        // Moved using unmodified velocity (0, -0.1, 0) -> y went from 64.2 to 64.1
        assertEquals(strider.physics().position.y, 64.1, 1.0E-6)
        // Afterwards floatStrider transformed (0, -0.1, 0) * 0.5 + (0, 0.05, 0) = (0, 0, 0)
        assertVec(strider.physics().velocity.unsafe, 0.0, 0.0, 0.0, 1.0E-6)
    }

    fun `29 experimental minecart zero total weight with positive step holds at anchor`() {
        val session = world()
        session.features = setOf(MINECART_IMPROVEMENTS)
        val cart = session.spawnEntity("minecart", Vec3d(0.0, 64.0, 0.0), id = 63) as Minecart

        session.sendMinecartSteps(
            63,
            AbstractMinecart.TrackStep(Vec3d(2.0, 64.0, 0.0), Vec3d.EMPTY, 0.0f, 0.0f, 1.0f),
            AbstractMinecart.TrackStep(Vec3d(4.0, 64.0, 0.0), Vec3d.EMPTY, 0.0f, 0.0f, -1.0f),
        )
        cart.forceTick()
        assertVec(cart.physics().position, 0.0, 64.0, 0.0, 0.0)
    }

    fun `experimental minecart velocity interpolates from the recorded anchor`() {
        val session = world()
        session.features = setOf(MINECART_IMPROVEMENTS)
        val cart = session.spawnEntity("minecart", Vec3d(0.0, 64.0, 0.0), id = 65) as Minecart

        session.sendMinecartSteps(65, AbstractMinecart.TrackStep(Vec3d(3.0, 64.0, 0.0), Vec3d(3.0, 0.0, 0.0), 0.0f, 0.0f, 1.0f))
        cart.forceTick()
        cart.forceTick()
        assertVec(cart.trackStep(1.0f)!!.velocity, 2.0, 0.0, 0.0, 1.0E-6)
    }

    fun `30 experimental minecart cache key reuses result on consecutive zero-weight batches`() {
        val session = world()
        session.features = setOf(MINECART_IMPROVEMENTS)
        val cart = session.spawnEntity("minecart", Vec3d(0.0, 64.0, 0.0), id = 64) as Minecart

        session.sendMinecartSteps(64, AbstractMinecart.TrackStep(Vec3d(5.0, 64.0, 0.0), Vec3d.EMPTY, 0.0f, 0.0f, 0.0f))
        cart.forceTick()
        assertVec(cart.physics().position, 5.0, 64.0, 0.0, 0.0)

        session.sendMinecartSteps(64, AbstractMinecart.TrackStep(Vec3d(7.0, 64.0, 0.0), Vec3d.EMPTY, 0.0f, 0.0f, 0.0f))
        cart.forceTick()
        assertVec(cart.physics().position, 5.0, 64.0, 0.0, 0.0)
    }

    fun `31 boat inside bubble column runs two inside-block passes`() {
        val session = world(floor = false)
        session[0, 64, 0] = session.state("bubble_column")
        val boat = session.spawnEntity("oak_boat", Vec3d(0.5, 64.0, 0.5)) as Boat
        boat.random = Random(42L)

        boat.forceTick()
        assertEquals(boat.physics().bubbleSplashChecks, 2)
    }

    fun `boat above bubble column queries the block above at the column position`() {
        for ((bottom, checks) in listOf(false to 2, true to 0)) {
            val session = world(floor = false)
            session[0, 64, 0] = session.state("bubble_column")
            session[0, 65, 0] = session.state("scaffolding").withProperties(BlockProperties.SCAFFOLDING_BOTTOM to bottom)
            val boat = session.spawnEntity("oak_boat", Vec3d(0.5, 64.5, 0.5)) as Boat
            boat.random = Random(42L)

            boat.forceTick()
            assertEquals(boat.physics().bubbleSplashChecks, checks)
        }
    }

    fun `boat bubble column splash uses the world insertion routine`() {
        val session = world(floor = false)
        session.world.entities.add(0, null, session.player)
        session.player.forceTeleport(Vec3d(0.5, 64.0, 0.5))
        val particles = ParticleTestUtil.recorder(session)
        val boat = session.spawnEntity("oak_boat", Vec3d(0.5, 64.0, 0.5)) as Boat
        session.profiles.particle.status = ParticleStatuses.ALL
        boat.random = ParticleTestUtil.Scripted(0)
        boat.physics().onAboveBubbleColumn(false)
        assertEquals(particles.count("splash"), 1)
        session.profiles.particle.status = ParticleStatuses.MINIMAL
        boat.random = ParticleTestUtil.Scripted(0)
        boat.physics().onAboveBubbleColumn(false)
        assertEquals(particles.count("splash"), 1)
        session.profiles.particle.status = ParticleStatuses.ALL
        session.player.forceTeleport(Vec3d(40.5, 64.0, 0.5))
        boat.random = ParticleTestUtil.Scripted(0)
        boat.physics().onAboveBubbleColumn(false)
        assertEquals(particles.count("splash"), 1)
    }

    fun `32 horse jump rearing gated by no-AI flag`() {
        val session = world()
        val player = session.spawn()
        val horse = session.spawnEntity("horse", Vec3d(0.0, 64.0, 0.0)) as Horse
        horse.equipment[EquipmentSlots.SADDLE] = session.saddleStack()
        player.attachment.vehicle = horse

        // No-AI set: bit 0x01 on MOB_FLAGS
        val mobFlagsField = Mob::class.java.getDeclaredField("FLAGS_DATA").apply { isAccessible = true }.get(null) as org.libreblock.data.entities.data.EntityDataField
        horse.data[mobFlagsField] = 0x01.toByte()
        horse.isEating = true
        horse.onPlayerJump(90)
        assertTrue(horse.physics().allowStandSliding)
        assertEquals(horse.physics().jumpPending, 1.0f, 1.0E-6f)
        assertFalse(horse.isRearing)
        assertTrue(horse.isEating)

        // No-AI clear: rears for 20 ticks and clears eating
        horse.data[mobFlagsField] = 0x00.toByte()
        horse.onPlayerJump(90)
        assertTrue(horse.isRearing)
        assertFalse(horse.isEating)
        assertEquals(horse.standCounter, 20)
    }

    fun `33 standard minecart rail projection and offset probes`() {
        val session = world()
        val cart = session.spawnEntity("minecart", Vec3d(5.5, 64.2, 7.5)) as Minecart

        assertNull(cart.physics().getPos(5.5, 64.2, 7.5))
        assertNull(cart.physics().getPosOffs(5.5, 64.2, 7.5, 0.3))
        assertNull(cart.physics().getPosOffs(5.5, 64.2, 7.5, -0.3))

        session[5, 64, 7] = session.railState(Shapes.EAST_WEST)
        assertVec(cart.physics().getPos(5.5, 64.2, 7.5)!!, 5.5, 64.0625, 7.5, 1.0E-6)
        assertVec(cart.physics().getPosOffs(5.5, 64.2, 7.5, 0.3)!!, 5.8, 64.0625, 7.5, 1.0E-6)
        assertVec(cart.physics().getPosOffs(5.5, 64.2, 7.5, -0.3)!!, 5.2, 64.0625, 7.5, 1.0E-6)
    }

    fun `34 horse and camel never climb ladders`() {
        val session = world()
        session[0, 64, 0] = session.state("ladder")
        val horse = session.spawnEntity("horse", Vec3d(0.5, 64.0, 0.5)) as Horse
        val camel = session.spawnEntity("camel", Vec3d(0.5, 64.0, 0.5), id = 111) as Camel
        val player = session.spawn()
        camel.equipment[EquipmentSlots.SADDLE] = session.saddleStack()
        player.attachment.vehicle = camel

        assertFalse(horse.physics().isClimbing())
        assertFalse(camel.physics().isClimbing())
    }

    fun `35 adult happy ghast seat 0 at yaw 30 uses table trig`() {
        val session = world(floor = false)
        val player = session.spawn()
        val ghast = session.spawnEntity("happy_ghast", Vec3d(0.0, 100.0, 0.0), yaw = 30.0f) as HappyGhast
        player.attachment.vehicle = ghast

        ghast.physics().updatePassengerPosition(player.physics())
        assertVec(player.physics().position, -0.8499529, 103.4, 1.4722703, 1.0E-7)
    }

    fun `36 experimental minecart single-precision prior rounding`() {
        val session = world()
        session.features = setOf(MINECART_IMPROVEMENTS)
        val cart = session.spawnEntity("minecart", Vec3d(0.0, 64.0, 0.0), id = 65) as Minecart
        val w1 = (3.0 * Math.pow(2.0, -25.0)).toFloat()

        session.sendMinecartSteps(
            65,
            AbstractMinecart.TrackStep(Vec3d(1.0, 64.0, 0.0), Vec3d.EMPTY, 0.0f, 0.0f, 1.0f),
            AbstractMinecart.TrackStep(Vec3d(4.0, 64.0, 0.0), Vec3d.EMPTY, 0.0f, 0.0f, w1),
        )

        cart.forceTick()
        cart.forceTick()
        cart.forceTick()
        assertVec(cart.physics().position, 4.0, 64.0, 0.0, 0.0)
    }

    fun `37 move_vehicle clamping rotation remainder and NaN handling`() {
        val session = world()
        val player = session.spawn()
        val boat = session.spawnEntity("oak_boat", Vec3d(10.0, 64.0, 20.0), yaw = 10.0f, pitch = 0.0f) as Boat
        boat.physics().onGround = true
        boat.physics.tickOldPosition = Vec3d(9.0, 63.0, 19.0)
        player.attachment.vehicle = boat
        session.packets()

        // 1: clamped position, yaw 400 -> 40, pitch -120 -> -90
        MoveVehicleS2CP(session.packetBuf {
            writeVec3d(Vec3d(40000000.0, 70.0, -35000000.0))
            writeFloat(400.0f)
            writeFloat(-120.0f)
        }).handle(session)
        assertVec(boat.physics().position, 30000000.0, 70.0, -30000000.0, 0.0)
        assertVec(boat.physics().oldPosition, 10.0, 64.0, 20.0, 0.0)
        assertVec(boat.physics().tickOldPosition, 30000000.0, 70.0, -30000000.0, 0.0)
        assertEquals(boat.physics().rotation.yaw, 40.0f)
        assertEquals(boat.physics().oldRotation.yaw, 40.0f)
        assertEquals(boat.physics().rotation.pitch, -90.0f)
        assertEquals(boat.physics().oldRotation.pitch, -90.0f)
        val r1 = session.packets().filterIsInstance<MoveVehicleC2SP>().single()
        assertVec(r1.position, 30000000.0, 70.0, -30000000.0, 0.0)
        assertEquals(r1.rotation.yaw, 40.0f)
        assertEquals(r1.rotation.pitch, -90.0f)
        assertTrue(r1.onGround)

        // 2: yaw -400 -> -40, pitch 30
        MoveVehicleS2CP(session.packetBuf {
            writeVec3d(Vec3d(10.0, 64.0, 20.0))
            writeFloat(-400.0f)
            writeFloat(30.0f)
        }).handle(session)
        assertVec(boat.physics().position, 10.0, 64.0, 20.0, 0.0)
        assertEquals(boat.physics().rotation.yaw, -40.0f)
        assertEquals(boat.physics().rotation.pitch, 30.0f)
        val r2 = session.packets().filterIsInstance<MoveVehicleC2SP>().single()
        assertEquals(r2.rotation.yaw, -40.0f)
        assertEquals(r2.rotation.pitch, 30.0f)

        // 3: NaN x -> nothing changes, reply still sent
        MoveVehicleS2CP(session.packetBuf {
            writeVec3d(Vec3d(Double.NaN, 64.0, 20.0))
            writeFloat(15.0f)
            writeFloat(15.0f)
        }).handle(session)
        assertVec(boat.physics().position, 10.0, 64.0, 20.0, 0.0)
        assertEquals(boat.physics().rotation.yaw, -40.0f)
        assertEquals(boat.physics().rotation.pitch, 30.0f)
        val r3 = session.packets().filterIsInstance<MoveVehicleC2SP>().single()
        assertVec(r3.position, 10.0, 64.0, 20.0, 0.0)
        assertEquals(r3.rotation.yaw, -40.0f)
        assertEquals(r3.rotation.pitch, 30.0f)
    }

    fun `shared riding rules step height sprinting inventory and passenger packet`() {
        val session = world()
        val player = session.spawn()
        player._id = 1
        session.world.entities.add(1, null, player)

        val horse = session.spawnEntity("horse", Vec3d(0.0, 64.0, 0.0), id = 80) as Horse
        horse.equipment[EquipmentSlots.SADDLE] = session.saddleStack()
        player.attachment.vehicle = horse

        // Statement 4: step height raised to >= 1.0
        assertTrue(horse.physics().stepHeight >= 1.0f)
        // Statement 7: horse cannot sprint, only camel can
        assertFalse(player.physics().canSprint(true))
        // Statement 8: inventory key sends OPEN_HORSE_INVENTORY
        session.packets()
        assertTrue(player.physics().openVehicleInventory())
        val cmd = session.packets().filterIsInstance<EntityActionC2SP>().single()
        assertEquals(cmd.action, EntityActionC2SP.EntityActions.OPEN_HORSE_INVENTORY)

        // Statement 25: skeleton horse water slowdown 0.96 and does not float while ridden
        val skel = session.spawnEntity("skeleton_horse", Vec3d(0.0, 64.0, 0.0), id = 81) as SkeletonHorse
        assertEquals(skel.physics().waterSlowdown, 0.96f)
        assertFalse(skel.physics().canFloatWhileRidden())

        // Statement 46: set_passengers snaps yaw on boat & sets mount.onboard / mount.sit overlay
        if (session.registries.messageType[DefaultMessageTypes.GAME] == null) session.registries.messageType.add(2, ChatMessageType(DefaultMessageTypes.GAME, TypeProperties("%s", listOf(ChatParameter.CONTENT), emptyMap()), null, ChatTextPositions.HOTBAR))
        val overlays = mutableListOf<String>()
        session.events.listen<ChatMessageEvent> { overlays += it.message.text.toString() }
        val boat = session.spawnEntity("oak_boat", Vec3d(0.0, 64.0, 0.0), yaw = 45.0f, id = 82) as Boat
        EntityPassengerS2CP(session.packetBuf {
            writeVarInt(82)
            writeVarInt(1)
            writeVarInt(1)
        }).handle(session)
        assertEquals(player.attachment.vehicle, boat)
        assertEquals(player.physics().rotation.yaw, 45.0f)
        assertTrue(overlays.single().contains("mount.onboard"), overlays.toString())

        val cushion = session.spawnEntity("cushion", Vec3d(0.0, 64.0, 0.0), id = 83) as Cushion
        EntityPassengerS2CP(session.packetBuf {
            writeVarInt(83)
            writeVarInt(1)
            writeVarInt(1)
        }).handle(session)
        assertEquals(player.attachment.vehicle, cushion)
        assertTrue(overlays.last().contains("mount.sit"), overlays.toString())
    }

    private fun PlaySession.riddenHorse(y: Double): Horse {
        val player = spawn()
        val horse = spawnEntity("horse", Vec3d(0.5, y, 0.5)) as Horse
        horse.equipment[EquipmentSlots.SADDLE] = saddleStack()
        player.attachment.vehicle = horse
        return horse
    }

    /** physics/movement 115 and 116, sound/step-fall 14 and 18: a controlled mount takes its fall distance from the inside-block pass. */
    fun `controlled mount fall distance in air, water, lava and on landing`() {
        val air = world(floor = false).riddenHorse(80.0)
        air.physics().velocity.put(Vec3d(0.0, -0.5, 0.0))
        air.forceTick()
        assertEquals(air.physics().position.y, 79.5, 1.0E-9)
        assertEquals(air.physics().fallDistance, 0.5f)
        air.forceTick()
        assertEquals(air.physics().fallDistance, 0.5f + (79.5 - air.physics().position.y).toFloat())

        val water = world(floor = false)
        water.world.fill(BlockPosition(-3, 60, -3), BlockPosition(3, 65, 3), water.state("water"))
        val wet = water.riddenHorse(66.2)
        wet.physics().fallDistance = 5.0f
        wet.physics().velocity.put(Vec3d(0.0, -0.5, 0.0))
        wet.forceTick()
        assertEquals(wet.physics().position.y, 65.7, 1.0E-9)
        assertEquals(wet.physics().fallDistance, 0.0f)

        val lava = world(floor = false)
        lava.world.fill(BlockPosition(-3, 60, -3), BlockPosition(3, 65, 3), lava.state("lava"))
        val hot = lava.riddenHorse(64.5)
        hot.physics().fallDistance = 4.0f
        hot.physics().velocity.put(Vec3d(0.0, -0.1, 0.0))
        hot.forceTick()
        val descent = 64.5 - hot.physics().position.y
        assertTrue(descent > 0.0, "descent $descent")
        assertEquals(hot.physics().fallDistance, (4.0f + descent.toFloat()) * 0.5f)

        val ground = world().riddenHorse(64.3)
        ground.physics().fallDistance = 2.0f
        ground.physics().velocity.put(Vec3d(0.0, -0.5, 0.0))
        ground.forceTick()
        assertTrue(ground.physics().onGround)
        assertEquals(ground.physics().position.y, 64.0, 1.0E-9)
        assertEquals(ground.physics().fallDistance, 0.0f)

        val sky = world(floor = false)
        val rider = sky.spawn()
        val ghast = sky.spawnEntity("happy_ghast", Vec3d(0.5, 100.0, 0.5)) as HappyGhast
        ghast.equipment[EquipmentSlots.BODY] = sky.harnessStack()
        rider.attachment.vehicle = ghast
        assertTrue(ghast.clientControlled)
        ghast.physics().velocity.put(Vec3d(0.0, -0.5, 0.0))
        ghast.forceTick()
        assertTrue(ghast.physics().position.y < 100.0)
        assertEquals(ghast.physics().fallDistance, 0.0f)
    }

    /** A ridden mount floats in the fluids of #entity_floatable, not in water by itself. */
    fun `5 ridden mount floats in entity_floatable fluids`() {
        fun rise(floatable: String): Double {
            val session = world(floor = false)
            session.world.fill(BlockPosition(-3, 60, -3), BlockPosition(3, 65, 3), session.state("water"))
            session.tags = TagManager(mapOf(MinecraftTagTypes.FLUID to TagList(mapOf(minecraft("entity_floatable") to Tag<RegistryItem>(setOf(session.registries.fluid[minecraft(floatable)]!!))))))
            val horse = session.riddenHorse(61.0)
            horse.forceTick()
            return horse.physics().velocity.y
        }
        assertEquals(rise("water") - rise("lava"), 0.04f.toDouble(), 1.0E-9)
    }

    /** physics/movement 75 and 76: a controlled mount bounces with the block restitution. */
    fun `controlled mount bounces on a bed`() {
        val session = world(floor = false)
        session.world.fill(BlockPosition(-2, 63, -2), BlockPosition(2, 63, 2), session.state("red_bed"))
        val horse = session.riddenHorse(63.5625)
        horse.physics().velocity.put(Vec3d(0.0, -1.0, 0.0))
        horse.forceTick()
        assertEquals(horse.physics().position.y, 63.5625, 1.0E-9)
        assertEquals(horse.physics().velocity.y, 0.6566, 1.0E-6)
    }

    fun `16 boat pushes only the local player`() {
        val session = world()
        val player = session.spawn(x = 1.0, z = 0.5)
        val boat = session.spawnEntity("oak_boat", Vec3d(0.5, FLOOR, 0.5), id = 70) as Boat
        val other = session.spawnEntity("oak_boat", Vec3d(1.2, FLOOR, 0.5), id = 71) as Boat
        val zombie = session.spawnEntity("zombie", Vec3d(0.2, FLOOR, 0.5), id = 72) as LivingEntity
        boat.forceTick()
        assertTrue(player.physics().velocity.x > 0.0)
        assertEquals(other.physics().velocity.x, 0.0)
        assertEquals(zombie.physics().velocity.x, 0.0)
    }

    fun `21 experimental minecart context and piston collision push`() {
        val session = world(floor = false)
        session.features = setOf(minecraft("vanilla"), MINECART_IMPROVEMENTS)
        session.world[BlockPosition(3, 63, 3)] = session.state("rail").withProperties(BlockProperties.RAILS_SHAPE to Shapes.ASCENDING_EAST)
        val stone = session.state("stone")
        for (position in listOf(BlockPosition(3, 62, 3), BlockPosition(4, 63, 3), BlockPosition(3, 63, 2))) session.world[position] = stone
        val cart = session.spawnEntity("minecart", Vec3d(3.5, FLOOR, 3.5), id = 70) as Minecart
        assertTrue(session.world.isSpaceEmpty(cart, AABB.BLOCK + BlockPosition(3, 62, 3)))
        assertTrue(session.world.isSpaceEmpty(cart, AABB.BLOCK + BlockPosition(4, 63, 3)))
        assertFalse(session.world.isSpaceEmpty(cart, AABB.BLOCK + BlockPosition(3, 63, 2)))
        cart.forceTick()
        assertTrue(cart.physics().onRails)

        session.spawn(x = 3.3, z = 3.5)
        session.world[BlockPosition(4, 64, 3)] = stone
        cart.physics().pistonMove(Vec3d(0.3, 0.0, 0.0), Directions.EAST)
        assertTrue(cart.physics().horizontalCollision)
        assertFalse(cart.physics().onRails)
        assertTrue(session.player.physics().velocity.x < 0.0)
    }

    fun `46 refused passenger mount still clears former vehicle`() {
        val session = world()
        val player = session.spawn()
        player._id = 1
        session.world.entities.add(1, null, player)
        val marker = session.spawnEntity("marker", Vec3d(0.0, FLOOR, 0.0), id = 83)
        session.world.entities.formerVehicle = 99
        if (session.registries.messageType[DefaultMessageTypes.GAME] == null) session.registries.messageType.add(2, ChatMessageType(DefaultMessageTypes.GAME, TypeProperties("%s", listOf(ChatParameter.CONTENT), emptyMap()), null, ChatTextPositions.HOTBAR))
        EntityPassengerS2CP(session.packetBuf {
            writeVarInt(83)
            writeVarInt(1)
            writeVarInt(1)
        }).handle(session)
        assertNull(player.attachment.vehicle)
        assertNull(session.world.entities.formerVehicle)
    }

    fun `additional edge cases happy ghast collidability strider bob nautilus bubbles dismount and non-authoritative move_vehicle`() {
        val session = world(floor = false)
        val player = session.spawn(0.0, 104.0, 0.0)
        player._id = 1
        session.world.entities.add(1, null, player)

        // Happy ghast collidability (statement 33)
        val ghast = session.spawnEntity("happy_ghast", Vec3d(0.0, 100.0, 0.0), id = 90) as HappyGhast
        assertTrue(ghast.isCollidableWith(player)) // player.y (104) >= ghast max.y (104)
        player.forceTeleport(Vec3d(0.0, 101.0, 0.0))
        assertFalse(ghast.isCollidableWith(player))
        ghast.staysStill = true
        assertTrue(ghast.isCollidableWith(player)) // stays-still makes collidable for any entity

        // Happy ghast backward pitch & input normalization (edge cases)
        ghast.staysStill = false
        ghast.equipment[EquipmentSlots.BODY] = session.harnessStack()
        ghast.attributes.getOrCreate(MinecraftAttributes.FLYING_SPEED).base = 0.05
        player.forceRotate(EntityRotation(0.0f, -30.0f))
        player.physics().input.forwards = -0.98f
        player.physics().input.jumping = false
        val backInput = ghast.physics().computeRiddenInput(player)
        // Backward multiplies both forward and up by -0.5 regardless of 0.98 magnitude
        assertTrue(backInput.z < 0.0 && backInput.y < 0.0)

        // Strider client rider bob (statement 41)
        val strider = session.spawnEntity("strider", Vec3d(0.0, 64.0, 0.0), id = 91) as Strider
        strider.walk.update(-0.5f, 1.0f, 1.0f)
        strider.walk.update(0.5f, 1.0f, 1.0f) // position 0, speed 0.5 clamped to 0.25f
        // cos(0) = 1.0 -> bob = 0.12f * 1.0f * 2.0f * 0.25f * 1.0f = 0.06f
        assertEquals(strider.passengerAttachment(player).y, 1.7 + 0.06f, 1.0E-6)

        // Nautilus bubbles & fluid push immunity (statements 38, 40)
        session.world.fill(BlockPosition(-2, 62, -2), BlockPosition(2, 66, 2), session.state("water"))
        val nautilus = session.spawnEntity("nautilus", Vec3d(0.5, 64.0, 0.5), yaw = 0.0f, pitch = 25.0f, id = 92) as Nautilus
        assertFalse(nautilus.physics().fluidPushable)
        player.forceTeleport(Vec3d(0.0, 64.0, 3.0))
        val (particles, _) = LevelEventTestUtil.setup(session)
        if (session.registries.particleType[BUBBLE] == null) session.registries.particleType.add(null, ParticleType(BUBBLE))
        nautilus.random = Random(1234L)
        repeat(30) { nautilus.forceTick() }
        assertTrue(particles.spawns.any { it.type == BUBBLE })

        // Dismount is server-authoritative: pressing shift never locally dismounts (statement 43)
        val boat = session.spawnEntity("oak_boat", Vec3d(0.0, 64.0, 0.0), id = 93) as Boat
        player.attachment.vehicle = boat
        player.input = PlayerMovementInput(sneak = true, forward = true)
        player.tickRiding()
        assertEquals(player.attachment.vehicle, boat)
        assertTrue(player.handsBusy) // statement 12

        // Non-authoritative move_vehicle is ignored with no reply (edge case)
        val cart = session.spawnEntity("minecart", Vec3d(5.0, 64.0, 5.0), id = 94) as Minecart
        player.attachment.vehicle = cart
        session.packets()
        MoveVehicleS2CP(session.packetBuf {
            writeVec3d(Vec3d(99.0, 64.0, 99.0))
            writeFloat(0.0f)
            writeFloat(0.0f)
        }).handle(session)
        assertVec(cart.physics().position, 5.0, 64.0, 5.0, 0.0)
        assertTrue(session.packets().filterIsInstance<MoveVehicleC2SP>().isEmpty())
    }

    fun `statement 12 only the hands-busy flag blocks attacking and item use`() {
        val session = world()
        val player = session.spawn(0.0, 64.0, 0.0)
        player.attachment.vehicle = session.spawnEntity("oak_boat", Vec3d(0.0, 64.0, 0.0), id = 95) as Boat
        player.input = PlayerMovementInput(forward = true)
        assertTrue(player.canInteract())
        player.handsBusy = true
        assertFalse(player.canInteract())
    }

    fun `only the steering passenger lowers the hands`() {
        val session = world()
        val player = session.spawn(0.0, 64.0, 0.0)
        val boat = session.spawnEntity("oak_boat", Vec3d(0.0, 64.0, 0.0), id = 95) as Boat
        val driver = session.spawnRemotePlayer()
        driver.attachment.vehicle = boat
        player.attachment.vehicle = boat
        player.input = PlayerMovementInput(forward = true)
        player.hands.height[1] = 1.0f
        repeat(3) { player.tickRiding() }
        assertFalse(player.handsBusy)
        assertEquals(player.hands.height[1], 1.0f)

        driver.attachment.vehicle = null
        repeat(3) { player.tickRiding() }
        assertTrue(player.handsBusy)
        assertTrue(player.hands.height[1] < 0.3f)
    }

    private fun LivingEntity.travel() {
        (physics() as LivingEntityPhysics<*>).travel(MovementInput())
    }

    fun `non-authoritative mounts ignore remote rider rotation and clear velocity`() {
        val session = world()
        session.world[BlockPosition(0, 64, 0)] = session.state("cobweb")
        val rider = session.spawnRemotePlayer()
        rider.forceRotate(EntityRotation(90.0f, -30.0f))

        fun assertUnrotatedAndStopped(mount: LivingEntity) {
            mount.physics().velocity.put(Vec3d(1.0, 2.0, 3.0))
            mount.travel()
            assertEquals(mount.physics().rotation.yaw, 0.0f)
            assertEquals(mount.physics().rotation.pitch, 0.0f)
            assertEquals(mount.physics().oldRotation.yaw, 0.0f)
            assertEquals(mount.bodyYaw, 0.0f)
            assertEquals(mount.physics().headYaw, 0.0f)
            assertVec(mount.physics().velocity.unsafe, 0.0, 0.0, 0.0, 0.0)
            assertEquals(mount.physics().movementMultiplier, Vec3d.EMPTY)

            mount.handleEvent(3)
            mount.physics().velocity.put(Vec3d(1.0, 2.0, 3.0))
            mount.travel()
            assertVec(mount.physics().velocity.unsafe, 1.0, 2.0, 3.0, 0.0)
        }

        val horse = session.spawnEntity("horse", Vec3d(0.0, 64.0, 0.0), id = 140) as Horse
        horse.equipment[EquipmentSlots.SADDLE] = session.saddleStack()
        rider.attachment.vehicle = horse
        assertFalse(horse.clientControlled)
        assertUnrotatedAndStopped(horse)

        rider.equipment[EquipmentSlots.MAIN_HAND] = session.itemStack("carrot_on_a_stick")
        val pig = session.spawnEntity("pig", Vec3d(0.0, 64.0, 0.0), id = 141) as Pig
        pig.equipment[EquipmentSlots.SADDLE] = session.saddleStack()
        rider.attachment.vehicle = pig
        assertFalse(pig.clientControlled)
        assertUnrotatedAndStopped(pig)

        rider.equipment[EquipmentSlots.MAIN_HAND] = session.itemStack("warped_fungus_on_a_stick")
        val strider = session.spawnEntity("strider", Vec3d(0.0, 64.0, 0.0), id = 142) as Strider
        strider.equipment[EquipmentSlots.SADDLE] = session.saddleStack()
        rider.attachment.vehicle = strider
        assertFalse(strider.clientControlled)
        assertUnrotatedAndStopped(strider)

        rider.equipment[EquipmentSlots.MAIN_HAND] = null
        val ghast = session.spawnEntity("happy_ghast", Vec3d(0.0, 64.0, 0.0), id = 143) as HappyGhast
        ghast.equipment[EquipmentSlots.BODY] = session.harnessStack()
        ghast.staysStill = false
        rider.attachment.vehicle = ghast
        assertFalse(ghast.clientControlled)
        assertUnrotatedAndStopped(ghast)

        val nautilus = session.spawnEntity("nautilus", Vec3d(0.0, 64.0, 0.0), id = 144) as Nautilus
        nautilus.loadOwner(UUID(0L, 0L))
        nautilus.equipment[EquipmentSlots.SADDLE] = session.saddleStack()
        rider.attachment.vehicle = nautilus
        assertFalse(nautilus.clientControlled)
        assertUnrotatedAndStopped(nautilus)
    }

    fun `dead and unridden mounts keep velocity in travel`() {
        val session = world()
        for ((name, id) in listOf("horse" to 150, "pig" to 151, "strider" to 152, "happy_ghast" to 153, "nautilus" to 154)) {
            val unridden = session.spawnEntity(name, Vec3d(0.0, 64.0, 0.0), id = id) as LivingEntity
            unridden.physics().velocity.put(Vec3d(1.0, 2.0, 3.0))
            unridden.travel()
            assertVec(unridden.physics().velocity.unsafe, 1.0, 2.0, 3.0, 0.0)

            val dead = session.spawnEntity(name, Vec3d(0.0, 64.0, 0.0), id = id + 10) as LivingEntity
            dead.handleEvent(3)
            assertEquals(dead.health, 0.0)
            dead.physics().velocity.put(Vec3d(1.0, 2.0, 3.0))
            dead.travel()
            assertVec(dead.physics().velocity.unsafe, 1.0, 2.0, 3.0, 0.0)
        }
    }

    fun `unridden mount keeps a server velocity through its tick`() {
        val session = world()
        val pig = session.spawnEntity("pig", Vec3d(0.0, 64.0, 0.0), id = 155) as Pig
        pig.physics().velocity.put(Vec3d(0.5, 0.25, 0.0))
        pig.forceTick()
        assertVec(pig.physics().velocity.unsafe, 0.49, 0.245, 0.0, 1.0E-9)
    }

    fun `a dead saddled horse still carrying the local player drags and keeps block effects`() {
        val session = world()
        session.world[BlockPosition(0, 64, 0)] = session.state("cobweb")
        val player = session.spawn(0.0, 64.0, 0.0)
        val horse = session.spawnEntity("horse", Vec3d(0.0, 64.0, 0.0), id = 156) as Horse
        horse.equipment[EquipmentSlots.SADDLE] = session.saddleStack()
        player.attachment.vehicle = horse
        assertTrue(horse.clientControlled)
        horse.handleEvent(3)
        assertEquals(horse.health, 0.0)
        assertFalse(horse.clientControlled)
        assertTrue(horse.isLocallyAuthoritative)

        horse.physics().velocity.put(Vec3d(0.5, 0.25, 0.0))
        horse.forceTick()
        assertFalse(horse.interpolator?.interpolating == true)
        assertVec(horse.physics().velocity.unsafe, 0.49, 0.245, 0.0, 1.0E-9)
        assertEquals(horse.physics().movementMultiplier, CobwebBlock.SLOW)
    }

    fun `a locally authoritative camel allows rider sprinting even when not client controlled`() {
        val session = world()
        val player = session.spawn(0.0, 64.0, 0.0)
        val type = session.registries.entityType[minecraft("camel")]!!
        val camel = object : Camel(session, type, EntityData(session), Vec3d(0.0, 64.0, 0.0), EntityRotation(0.0f, 0.0f)) {
            override val clientControlled: Boolean get() = false
        }
        camel.init()
        camel._id = 157
        session.world.entities.add(157, null, camel)
        camel.equipment[EquipmentSlots.SADDLE] = session.saddleStack()
        player.attachment.vehicle = camel
        assertFalse(camel.clientControlled)
        assertTrue(camel.isLocallyAuthoritative)
        assertTrue(player.physics().canSprint(true))
    }

    fun `a dead locally authoritative mount still sends move_vehicle and sprint command`() {
        val session = world()
        val player = session.spawn(0.0, 64.0, 0.0)
        player._id = 1
        session.world.entities.add(1, null, player)
        val horse = session.spawnEntity("horse", Vec3d(0.0, 64.0, 0.0), id = 159) as Horse
        horse.equipment[EquipmentSlots.SADDLE] = session.saddleStack()
        player.attachment.vehicle = horse
        horse.handleEvent(3)
        assertFalse(horse.clientControlled)
        assertTrue(horse.isLocallyAuthoritative)
        player.input = PlayerMovementInput(forward = true, sprint = true)
        session.packets()
        player.forceTick()
        player.isSprinting = true
        player.physics().sendMovement()
        val packets = session.packets()
        assertTrue(packets.any { it is MoveVehicleC2SP }, packets.toString())
        assertTrue(packets.any { it is EntityActionC2SP && it.action == EntityActionC2SP.EntityActions.START_SPRINTING && it.entityId == player.id }, packets.toString())
    }

    fun `a grounded unridden sitting camel keeps a server velocity through its tick`() {
        val session = world()
        session.world.time = WorldTime(age = 100L)
        val camel = session.spawnEntity("camel", Vec3d(0.0, 64.0, 0.0), id = 157) as Camel
        camel.lastPoseTick = -1L
        camel.data[Entity.POSE_DATA] = Poses.SITTING
        assertTrue(camel.refusesToMove)
        camel.physics().onGround = true
        camel.physics().velocity.put(Vec3d(0.5, 0.0, 0.25))
        camel.forceTick()
        assertTrue(camel.physics().onGround)
        assertVec(camel.physics().velocity.unsafe, 0.49, 0.0, 0.245, 1.0E-9)
    }

    fun `a camel entering a pose transition drops its queued dash`() {
        val session = world()
        session.world.time = WorldTime(age = 100L)
        val player = session.spawn(yaw = 0.0f, pitch = 0.0f)
        val camel = session.spawnEntity("camel", Vec3d(0.0, 64.0, 0.0), id = 158) as Camel
        camel.equipment[EquipmentSlots.SADDLE] = session.saddleStack()
        camel.lastPoseTick = 0L
        camel.physics().onGround = true
        player.attachment.vehicle = camel
        camel.onPlayerJump(90)
        assertEquals(camel.physics().jumpPending, 1.0f)

        camel.lastPoseTick = 90L
        assertTrue(camel.inPoseTransition)
        camel.physics().onGround = true
        camel.physics().velocity.clear()
        camel.physics().travel(MovementInput())
        assertEquals(camel.physics().jumpPending, 0.0f)
        assertEquals(camel.dashCooldown, 0)
        assertFalse(camel.dashing)
        assertEquals(camel.physics().velocity.x, 0.0)
        assertEquals(camel.physics().velocity.z, 0.0)
    }

    fun `a negative jump charge counts as zero for a nautilus`() {
        val session = world()
        session.world.time = WorldTime(age = 100L)
        val nautilus = session.spawnEntity("nautilus", Vec3d(0.0, 64.0, 0.0), id = 163) as Nautilus
        nautilus.equipment[EquipmentSlots.SADDLE] = session.saddleStack()
        nautilus.data[TamableAnimal::class.java.getDeclaredField("FLAGS_DATA").apply { isAccessible = true }.get(null) as EntityDataField] = 0x04.toByte()
        session.spawn().attachment.vehicle = nautilus
        nautilus.onPlayerJump(-80)
        assertEquals(nautilus.physics().dashPending, 0.4f)
    }

    fun `a horse jump released in the air is performed after landing`() {
        val session = world()
        val player = session.spawn(yaw = 0.0f, pitch = 0.0f)
        val horse = session.spawnEntity("horse", Vec3d(0.0, 64.5, 0.0), id = 159) as Horse
        horse.equipment[EquipmentSlots.SADDLE] = session.saddleStack()
        horse.attributes.getOrCreate(MinecraftAttributes.HORSE_JUMP_STRENGTH).base = 0.7
        player.attachment.vehicle = horse
        horse.forceTick()
        assertFalse(horse.physics().onGround)
        horse.onPlayerJump(90)

        var ticks = 0
        while (!horse.physics().onGround && ticks++ < 20) horse.forceTick()
        assertTrue(horse.physics().onGround)
        assertEquals(horse.physics().position.y, 64.0, 1.0E-9)
        assertEquals(horse.physics().jumpPending, 1.0f)

        horse.forceTick()
        assertEquals(horse.physics().position.y, 64.7, 1.0E-6)
        assertEquals(horse.physics().jumpPending, 0.0f)
        assertTrue(horse.physics().isJumping)

        ticks = 0
        while (!horse.physics().onGround && ticks++ < 40) horse.forceTick()
        assertFalse(horse.physics().isJumping)
        horse.forceTick()
        assertEquals(horse.physics().position.y, 64.0, 1.0E-9)
    }

    fun `pig and strider boost advances while ridden without local control`() {
        val session = world()
        val player = session.spawn()
        val pig = session.spawnEntity("pig", Vec3d(0.0, 64.0, 0.0), id = 160) as Pig
        pig.equipment[EquipmentSlots.SADDLE] = session.saddleStack()
        player.attachment.vehicle = pig
        pig.data[Pig.BOOST_TIME_DATA] = 200
        assertNull(pig.primaryPassenger)
        pig.forceTick()
        assertEquals(pig.steering.boostTime, 1)
        pig.steering.boostTime = 200
        pig.forceTick()
        pig.forceTick()
        assertFalse(pig.steering.boosting)
        assertEquals(pig.boostTime, 0)

        val strider = session.spawnEntity("strider", Vec3d(0.0, 64.0, 0.0), id = 161) as Strider
        strider.equipment[EquipmentSlots.SADDLE] = session.saddleStack()
        player.attachment.vehicle = strider
        strider.data[Strider.TIME_TO_BOOST_DATA] = 200
        assertNull(strider.primaryPassenger)
        strider.forceTick()
        assertEquals(strider.steering.boostTime, 1)

        val remote = session.spawnRemotePlayer(260)
        remote.equipment[EquipmentSlots.MAIN_HAND] = session.itemStack("carrot_on_a_stick")
        val pig2 = session.spawnEntity("pig", Vec3d(0.0, 64.0, 0.0), id = 162) as Pig
        pig2.equipment[EquipmentSlots.SADDLE] = session.saddleStack()
        pig2.data[Pig.BOOST_TIME_DATA] = 200
        remote.attachment.vehicle = pig2
        assertFalse(pig2.clientControlled)
        pig2.forceTick()
        assertEquals(pig2.steering.boostTime, 1)

        remote.equipment[EquipmentSlots.MAIN_HAND] = session.itemStack("warped_fungus_on_a_stick")
        val strider2 = session.spawnEntity("strider", Vec3d(0.0, 64.0, 0.0), id = 163) as Strider
        strider2.equipment[EquipmentSlots.SADDLE] = session.saddleStack()
        strider2.data[Strider.TIME_TO_BOOST_DATA] = 200
        remote.attachment.vehicle = strider2
        assertFalse(strider2.clientControlled)
        strider2.forceTick()
        assertEquals(strider2.steering.boostTime, 1)
    }

    fun `camel stand up and input require local control`() {
        val session = world()
        session.world.time = WorldTime(age = 200L)
        val player = session.spawn(yaw = 0.0f, pitch = 0.0f)
        player.physics().input.forwards = 1.0f

        val camel = session.spawnEntity("camel", Vec3d(0.0, 64.0, 0.0), id = 164) as Camel
        camel.equipment[EquipmentSlots.SADDLE] = session.saddleStack()
        camel.lastPoseTick = -100L
        camel.data[Entity.POSE_DATA] = Poses.SITTING
        player.attachment.vehicle = camel
        assertTrue(camel.clientControlled)

        camel.physics().travel(MovementInput())
        assertFalse(camel.isCamelSitting)
        assertEquals(camel.lastPoseTick, 200L)
        assertEquals(camel.pose, Poses.STANDING)

        session.world.time = WorldTime(age = 300L)
        camel.physics().velocity.clear()
        camel.physics().onGround = true
        camel.physics().travel(MovementInput())
        assertTrue(camel.physics().velocity.z > 0.0)

        val remote = session.spawnRemotePlayer(261)
        remote.forceRotate(EntityRotation(90.0f, 0.0f))
        remote.physics().input.forwards = 1.0f
        val sitting = session.spawnEntity("camel", Vec3d(0.0, 64.0, 0.0), id = 165) as Camel
        sitting.equipment[EquipmentSlots.SADDLE] = session.saddleStack()
        sitting.lastPoseTick = -100L
        sitting.data[Entity.POSE_DATA] = Poses.SITTING
        remote.attachment.vehicle = sitting
        assertFalse(sitting.clientControlled)
        sitting.physics().travel(MovementInput())
        assertTrue(sitting.isCamelSitting)
        assertEquals(sitting.lastPoseTick, -100L)
        assertEquals(sitting.pose, Poses.SITTING)

        val standing = session.spawnEntity("camel", Vec3d(0.0, 64.0, 0.0), id = 166) as Camel
        standing.equipment[EquipmentSlots.SADDLE] = session.saddleStack()
        standing.lastPoseTick = 0L
        standing.physics().onGround = true
        standing.physics().velocity.clear()
        remote.attachment.vehicle = standing
        assertFalse(standing.clientControlled)
        standing.physics().travel(MovementInput())
        assertEquals(standing.physics().rotation.yaw, 0.0f)
        assertVec(standing.physics().velocity.unsafe, 0.0, 0.0, 0.0, 0.0)
        assertVec(standing.physics().position, 0.0, 64.0, 0.0, 0.0)
    }

    fun `minecart ticks keep pitch and reduce angles modulo 360`() {
        val session = world()
        val cart = session.spawnEntity("minecart", Vec3d(0.0, 64.0, 0.0), id = 170) as Minecart
        cart.physics().forceSetRotation(EntityRotation(400.0f, 120.0f))
        cart.forceTick()
        assertEquals(cart.physics().rotation.yaw, 40.0f)
        assertEquals(cart.physics().rotation.pitch, 120.0f)
        cart.physics().forceSetRotation(EntityRotation(-400.0f, -120.0f))
        cart.forceTick()
        assertEquals(cart.physics().rotation.yaw, -40.0f)
        assertEquals(cart.physics().rotation.pitch, -120.0f)

        val expSession = world()
        expSession.features = setOf(MINECART_IMPROVEMENTS)
        val expCart = expSession.spawnEntity("minecart", Vec3d(0.0, 64.0, 0.0), id = 171) as Minecart
        expSession.sendMinecartSteps(171, AbstractMinecart.TrackStep(Vec3d(1.0, 64.0, 0.0), Vec3d.EMPTY, -135.0f, 135.0f, 0.0f))
        expCart.forceTick()
        assertEquals(expCart.physics().rotation.yaw, -135.0f, 1.0E-4f)
        assertEquals(expCart.physics().rotation.pitch, 135.0f, 1.0E-4f)
    }

    private companion object {
        val MINECART_IMPROVEMENTS = minecraft("minecart_improvements")
        val BUBBLE = minecraft("bubble")
    }
}
