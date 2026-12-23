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
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.animal.horse.Camel
import org.libreblock.data.entities.entities.animal.horse.Horse
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.data.physics.spec.MovementSpecUtil.FLOOR
import org.libreblock.data.physics.spec.MovementSpecUtil.packets
import org.libreblock.data.physics.spec.MovementSpecUtil.spawn
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.world.time.WorldTime
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.entity.EntityActionC2SP
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Charging a mount's jump. */
@Test(groups = ["physics"], dependsOnGroups = ["block"])
class MountJumpSpecIT {
    private val jump = PlayerMovementInput(jump = true)

    private fun world() = MovementSpecUtil.world().apply { world.time = WorldTime(age = 1000L) }

    private fun PlaySession.mount(name: String): Entity {
        val entity = registries.entityType[minecraft(name)]!!.build(this, Vec3d(0.5, FLOOR, 0.5), EntityRotation.EMPTY, EntityData(this), null)!!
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
}
