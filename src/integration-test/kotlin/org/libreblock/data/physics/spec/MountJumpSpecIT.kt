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
import org.libreblock.data.container.Container
import org.libreblock.data.container.ContainerClicks
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.HorseMenu
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.animal.horse.Camel
import org.libreblock.data.entities.entities.animal.horse.CamelHusk
import org.libreblock.data.entities.entities.animal.horse.Horse
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.data.physics.spec.MovementSpecUtil.FLOOR
import org.libreblock.data.physics.spec.MovementSpecUtil.packets
import org.libreblock.data.physics.spec.MovementSpecUtil.spawn
import org.libreblock.data.physics.spec.MovementSpecUtil.state
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.time.WorldTime
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.entity.EntityActionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.RotationC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.vehicle.MoveVehicleC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.vehicle.VehicleInputC2SP
import org.libreblock.protocol.packets.s2c.play.container.ContainerItemS2CP
import org.libreblock.protocol.packets.s2c.play.container.OpenEntityContainerS2CP
import org.libreblock.protocol.packets.s2c.play.entity.EntityEquipmentS2CP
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
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.DataProvider
import org.testng.annotations.Test

/** Charging a mount's jump. */
@Test(groups = ["physics"], dependsOnGroups = ["block"])
class MountJumpSpecIT {
    private val jump = PlayerMovementInput(jump = true)

    private fun world() = MovementSpecUtil.world().apply { world.time = WorldTime(age = 1000L) }

    private fun PlaySession.mount(name: String): Entity {
        // the registry of the tests predates the camel husk
        val entity = registries.entityType[minecraft(name)]?.build(this, Vec3d(0.5, FLOOR, 0.5), EntityRotation.EMPTY, EntityData(this), null)
            ?: CamelHusk.build(this, registries.entityType[minecraft("camel")]!!, EntityData(this), Vec3d(0.5, FLOOR, 0.5), EntityRotation.EMPTY)
        entity.init()
        world.entities.add(100, null, entity)
        entity._id = 100
        val saddle = registries.item[minecraft("saddle")] ?: object : Item(minecraft("saddle")) {}
        (entity as LivingEntity).equipment[EquipmentSlots.SADDLE] = ItemStack(saddle)
        return entity
    }

    private fun PlaySession.driver(name: String): Pair<LocalPlayerEntity, Entity> {
        val mount = mount(name)
        val player = spawn()
        player.attachment.vehicle = mount
        assertEquals(mount.primaryPassenger, player)
        player.tickRiding()
        packets()
        return Pair(player, mount)
    }

    private fun PlaySession.remote(): RemotePlayerEntity {
        val remote = RemotePlayerEntity(this, registries.entityType[minecraft("player")]!!, EntityData(this), Vec3d.EMPTY, EntityRotation.EMPTY, PlayerAdditional("remote"))
        remote.init()
        world.entities.add(200, null, remote)
        remote._id = 200
        return remote
    }

    private fun LocalPlayerEntity.ride(input: PlayerMovementInput, ticks: Int = 1) {
        this.input = input
        repeat(ticks) { tickRiding() }
    }

    private fun LocalPlayerEntity.commands() = session.packets().filterIsInstance<EntityActionC2SP>().filter { it.action == EntityActionC2SP.EntityActions.START_JUMPING_WITH_HORSE }.map { it.parameter }

    private fun LocalPlayerEntity.counter() = physics().javaClass.getDeclaredField("jumpRidingTicks").apply { isAccessible = true }.getInt(physics())

    private fun charge(held: Int, scale: Float, data: Int) {
        val (player, horse) = world().driver("horse")
        player.ride(jump, 1 + held)
        assertEquals(player.physics().jumpRidingScale, scale, 1.0E-6f)
        player.ride(PlayerMovementInput())
        assertEquals(player.commands(), listOf(data))
        assertEquals(player.counter(), -10)
        assertEquals(player.physics().jumpRidingScale, scale, 1.0E-6f)
        assertTrue((horse as Horse).isRearing)
    }

    fun `held 5 ticks`() = charge(5, 0.5f, 50)

    fun `held 10 ticks`() = charge(10, 1.0f, 100)

    fun `held 11 ticks`() = charge(11, 0.9f, 90)

    fun `the second rider of a camel neither charges nor toggles flight`() {
        val session = world()
        val camel = session.mount("camel") as Camel
        session.remote().attachment.vehicle = camel
        val player = session.spawn()
        player.attachment.vehicle = camel
        player.abilities = player.abilities.copy(allowFly = true)
        assertTrue(camel.canJump)
        assertNull(player.physics().jumpableVehicle)
        player.ride(PlayerMovementInput())
        session.packets()
        player.ride(jump)
        player.ride(PlayerMovementInput(), 2)
        player.ride(jump, 3)
        assertFalse(player.abilities.flying)
        assertEquals(player.physics().jumpRidingScale, 0.0f)
        player.ride(PlayerMovementInput())
        assertEquals(player.commands(), emptyList<Int>())
    }

    fun `a mount that cannot jump keeps the flight window running`() {
        val session = world()
        val pig = session.mount("pig")
        val player = session.spawn()
        player.attachment.vehicle = pig
        player.abilities = player.abilities.copy(allowFly = true)
        player.ride(PlayerMovementInput())
        player.ride(jump)
        player.ride(PlayerMovementInput())
        player.ride(jump)
        assertFalse(player.abilities.flying)
        player.attachment.vehicle = null
        player.ride(PlayerMovementInput())
        player.ride(jump)
        assertTrue(player.abilities.flying)
    }

    fun `a camel cooling down toggles flight and shows the cooldown sprite`() {
        val (player, camel) = world().driver("camel")
        (camel as Camel).dashCooldown = 30
        player.abilities = player.abilities.copy(allowFly = true)
        player.ride(jump)
        player.ride(PlayerMovementInput(), 2)
        player.ride(jump)
        assertTrue(player.abilities.flying)
        assertEquals(player.physics().jumpRidingScale, 0.0f)
        val vehicle = player.physics().jumpableVehicle
        assertNotNull(vehicle)
        assertNull(HudSpec.jumpProgress(player.physics().jumpRidingScale, vehicle!!.jumpCooldown))
        assertEquals(player.commands(), emptyList<Int>())
    }

    private fun cooledDown(): Pair<LocalPlayerEntity, Camel> {
        val (player, camel) = world().driver("camel")
        player.ride(jump)
        player.ride(PlayerMovementInput())
        assertEquals(player.commands(), listOf(0))
        (camel as Camel).dashCooldown = 5
        player.ride(jump, 3)
        assertEquals(player.counter(), -10)
        assertEquals(player.physics().jumpRidingScale, 0.0f)
        camel.dashCooldown = 0
        camel.physics().onGround = true
        return Pair(player, camel)
    }

    fun `a jump held through the cooldown charges from below 0`() {
        val (player, _) = cooledDown()
        for (scale in floatArrayOf(-0.8f, -0.6f, -0.4f, -0.2f, 0.0f, 0.1f, 0.2f)) {
            player.ride(jump)
            assertEquals(player.physics().jumpRidingScale, scale, 1.0E-6f)
            assertEquals(HudSpec.jumpProgress(player.physics().jumpRidingScale, 0) == 0, scale <= 0.0f)
        }
    }

    fun `a release during the negative part sends a negative number`() {
        val (player, camel) = cooledDown()
        player.ride(jump)
        player.ride(PlayerMovementInput())
        assertEquals(player.commands(), listOf(-80))
        assertEquals(camel.physics().jumpPending, 0.4f)
    }

    fun `a horse does not rear for a negative number`() {
        val (_, horse) = world().driver("horse")
        (horse as Horse).onPlayerJump(-80)
        assertEquals(horse.physics().jumpPending, 0.4f)
        assertFalse(horse.isRearing)
    }

    fun `a release on the tick the cooldown ends sends charge 0`() {
        val (player, camel) = world().driver("camel")
        (camel as Camel).dashCooldown = 2
        player.ride(jump, 2)
        camel.dashCooldown = 0
        player.ride(PlayerMovementInput())
        assertEquals(player.commands(), listOf(0))
    }

    fun `a camel that starts to sit drops the charge without a command`() {
        val (player, camel) = world().driver("camel")
        player.ride(jump, 6)
        assertEquals(player.physics().jumpRidingScale, 0.5f, 1.0E-6f)
        (camel as Camel).lastPoseTick = -1000L
        player.ride(PlayerMovementInput())
        assertEquals(player.physics().jumpRidingScale, 0.0f)
        assertEquals(player.commands(), emptyList<Int>())
        assertEquals(player.counter(), 5)
    }

    private fun PlaySession.menu(mount: Entity): HorseMenu {
        tags = TagManager(mapOf(MinecraftTagTypes.ENTITY_TYPE to TagList(mapOf(HorseMenu.CAN_EQUIP_SADDLE to Tag<RegistryItem>(setOf(mount.type))))))
        OpenEntityContainerS2CP(buffer { writeVarInt(1); writeVarInt(0); writeInt(100) }).handle(this)
        return player.items.opened as HorseMenu
    }

    private fun PlaySession.buffer(write: PlayOutByteBuffer.() -> Unit) = PlayInByteBuffer(PlayOutByteBuffer(this).apply(write).toArray(), this)

    fun `a saddle taken out of the mount screen ends control and charge at once`() {
        val (player, horse) = world().driver("horse")
        val session = player.session
        val menu = session.menu(horse)
        val saddle = (horse as LivingEntity).equipment[EquipmentSlots.SADDLE]
        assertSame(menu.slots[0].stack, saddle)
        player.ride(jump, 6)
        assertEquals(player.physics().jumpRidingScale, 0.5f, 1.0E-6f)
        session.packets()

        ContainerClicks.click(menu, 0, 0, Container.PICKUP)
        assertNull(horse.equipment[EquipmentSlots.SADDLE])
        assertSame(player.attachment.vehicle, horse)
        assertNull(horse.primaryPassenger)
        player.ride(PlayerMovementInput())
        player.physics().sendMovement()
        assertEquals(player.physics().jumpRidingScale, 0.0f)
        val packets = session.packets()
        assertTrue(packets.any { it is RotationC2SP }, packets.toString())
        assertFalse(packets.any { it is MoveVehicleC2SP || it is EntityActionC2SP }, packets.toString())

        ContainerClicks.click(menu, 0, 0, Container.PICKUP)
        assertNotNull(horse.equipment[EquipmentSlots.SADDLE])
        assertSame(horse.primaryPassenger, player)
        player.ride(PlayerMovementInput())
        player.physics().sendMovement()
        assertTrue(session.packets().any { it is MoveVehicleC2SP })
    }

    fun `the server writes the equipment of the mount through its screen and the other way round`() {
        val (player, horse) = world().driver("horse")
        val session = player.session
        val menu = session.menu(horse)
        val saddle = (horse as LivingEntity).equipment[EquipmentSlots.SADDLE]!!
        ContainerItemS2CP(session.buffer { writeVarInt(1); writeVarInt(1); writeShort(0); writeVarInt(0) }).handle(session)
        assertNull(horse.equipment[EquipmentSlots.SADDLE])
        assertNull(horse.primaryPassenger)
        horse.equipment[EquipmentSlots.SADDLE] = saddle
        assertSame(menu.slots[0].stack, saddle)
        EntityEquipmentS2CP(session.buffer { writeVarInt(100); writeByte(EquipmentSlots.SADDLE.ordinal); writeVarInt(0) }).handle(session)
        assertNull(menu.slots[0].stack)
        val armor = ItemStack(object : Item(minecraft("iron_horse_armor")) {})
        horse.equipment[EquipmentSlots.BODY] = armor
        assertSame(menu.slots[1].stack, armor)
    }

    private fun LocalPlayerEntity.doubleJump() {
        abilities = abilities.copy(allowFly = true)
        ride(jump)
        ride(PlayerMovementInput(), 2)
        ride(jump)
    }

    fun `a creative rider controlling a saddled horse toggles flight`() {
        val (player, _) = world().driver("horse")
        player.doubleJump()
        assertTrue(player.abilities.flying)
    }

    fun `a creative rider in a boat does not toggle flight`() {
        val session = world()
        val boat = Boat.build(session, session.registries.entityType[Boat]!!, EntityData(session), Vec3d(0.5, FLOOR, 0.5), EntityRotation.EMPTY)
        boat.init()
        session.world.entities.add(100, null, boat)
        boat._id = 100
        val player = session.spawn()
        player.attachment.vehicle = boat
        player.ride(PlayerMovementInput())
        player.doubleJump()
        assertFalse(player.abilities.flying)
    }

    private fun sittingCamel(lastPose: Long, name: String = "camel", yaw: Float = 90.0f): Pair<LocalPlayerEntity, Camel> {
        val (player, camel) = world().driver(name)
        camel as Camel
        camel.lastPoseTick = lastPose
        camel.data[Entity.POSE_DATA] = Poses.SITTING
        camel.physics().onGround = true
        player.forceRotate(EntityRotation(yaw, 0.0f))
        return Pair(player, camel)
    }

    /** One client tick at game time [time]: the mount first, then its rider with [input]. */
    private fun LocalPlayerEntity.clientTick(time: Long, input: PlayerMovementInput) {
        session.world.time = WorldTime(age = time)
        (attachment.vehicle as Camel).forceTick()
        ride(input)
    }

    @Test(dataProvider = "camels")
    fun `forward stands a sitting camel up and it moves 52 ticks later`(name: String) {
        val (player, camel) = sittingCamel(-1000L, name)
        val forward = PlayerMovementInput(forward = true)
        player.clientTick(1099L, PlayerMovementInput())
        player.clientTick(1100L, forward)
        assertTrue(camel.isCamelSitting)
        val start = camel.physics().position
        player.clientTick(1101L, forward)
        assertEquals(camel.lastPoseTick, 1101L)
        assertEquals(camel.pose, Poses.STANDING)
        for (time in 1102L..1152L) {
            player.clientTick(time, forward)
            assertEquals(camel.physics().position.x, start.x, "$time")
            assertEquals(camel.physics().position.z, start.z, "$time")
            assertEquals(camel.physics().rotation.yaw, 0.0f, "$time")
            assertNull(player.physics().jumpableVehicle, "$time")
        }
        player.clientTick(1153L, forward)
        assertTrue(camel.physics().position.x < start.x)
        assertEquals(camel.physics().rotation.yaw, 90.0f)
        assertNotNull(player.physics().jumpableVehicle)
        assertEquals(player.commands(), emptyList<Int>())
    }

    @DataProvider
    fun camels() = arrayOf(arrayOf("camel"), arrayOf("camel_husk"))

    fun `forward held since the sitting down stands the camel up after 40 ticks`() {
        val (player, camel) = sittingCamel(-1000L)
        for (time in 1010L..1039L) {
            player.clientTick(time, PlayerMovementInput(forward = true))
            assertTrue(camel.isCamelSitting, "$time")
        }
        player.clientTick(1040L, PlayerMovementInput(forward = true))
        assertEquals(camel.lastPoseTick, 1040L)
    }

    fun `forward and backward together leave the camel sitting`() {
        val (player, camel) = sittingCamel(-1000L)
        for (time in 1100L..1110L) player.clientTick(time, PlayerMovementInput(forward = true, backward = true))
        assertEquals(camel.lastPoseTick, -1000L)
    }

    fun `jump on a sitting camel sends only the input`() {
        val (player, camel) = sittingCamel(-1000L)
        player.clientTick(1100L, PlayerMovementInput())
        player.physics().sendMovement()
        player.session.packets()
        player.clientTick(1101L, jump)
        player.physics().sendMovement()
        assertNull(player.physics().jumpableVehicle)
        player.clientTick(1102L, PlayerMovementInput())
        player.physics().sendMovement()
        val packets = player.session.packets()
        assertEquals(packets.count { it is VehicleInputC2SP }, 2, packets.toString())
        assertFalse(packets.any { it is EntityActionC2SP }, packets.toString())
        assertTrue(camel.isCamelSitting)
    }

    fun `the charge starts on the tick the standing up ends`() {
        val (player, camel) = sittingCamel(-1000L)
        camel.lastPoseTick = 1000L
        camel.data[Entity.POSE_DATA] = Poses.STANDING
        for (time in 1045L..1051L) player.clientTick(time, jump)
        assertEquals(player.physics().jumpRidingScale, 0.0f)
        player.clientTick(1052L, jump)
        assertEquals(player.physics().jumpRidingScale, 0.1f, 1.0E-6f)
    }

    fun `a sitting camel in water stands at once and moves in the next tick`() {
        val (player, camel) = sittingCamel(-1000L)
        player.session.world.fill(BlockPosition(-3, 64, -3), BlockPosition(3, 66, 3), player.session.state("water"))
        player.input = PlayerMovementInput(forward = true)
        player.clientTick(4999L, PlayerMovementInput())
        camel.lastPoseTick = -4990L
        camel.data[Entity.POSE_DATA] = Poses.SITTING
        player.clientTick(5000L, PlayerMovementInput(forward = true))
        assertEquals(camel.lastPoseTick, 4947L)
        assertEquals(camel.pose, Poses.STANDING)
        assertFalse(camel.refusesToMove)
        val x = camel.physics().position.x
        player.clientTick(5001L, PlayerMovementInput(forward = true))
        assertTrue(camel.physics().position.x < x)
    }

    fun `a server pose time replaces the local one and one ahead of the clock counts as in transition`() {
        val (player, camel) = sittingCamel(-1000L)
        player.clientTick(1100L, PlayerMovementInput(forward = true))
        player.clientTick(1101L, PlayerMovementInput())
        assertEquals(camel.lastPoseTick, 1101L)
        camel.lastPoseTick = 1110L
        player.session.world.time = WorldTime(age = 1105L)
        assertTrue(camel.inPoseTransition)
        player.session.world.time = WorldTime(age = 1161L)
        assertTrue(camel.refusesToMove)
        player.session.world.time = WorldTime(age = 1162L)
        assertFalse(camel.refusesToMove)
    }

    fun `a sitting camel in the air keeps its horizontal velocity`() {
        val (player, camel) = sittingCamel(-1000L)
        camel.physics().forceTeleport(Vec3d(0.5, FLOOR + 5.0, 0.5))
        camel.physics().onGround = false
        camel.physics().velocity.put(Vec3d(0.5, 0.0, 0.0))
        player.session.world.time = WorldTime(age = 1100L)
        camel.forceTick()
        assertTrue(camel.physics().velocity.x > 0.4)
    }
}
