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

package org.libreblock.data.physics.riding

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.physics.PhysicsTestUtil.assertGround
import org.libreblock.data.physics.PhysicsTestUtil.assertPosition
import org.libreblock.data.physics.PhysicsTestUtil.assertVelocity
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.data.registries.item.items.fishing.rod.OnAStickItem
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.test.IT
import org.testng.Assert.*
import org.testng.annotations.Test

@Test(groups = ["physics"], dependsOnGroups = ["block"])
class PigRidingTest : AbstractRidingTest<Pig>() {


    override fun constructVehicle(session: PlaySession): Entity {
        val type = session.registries.entityType[Pig]!!
        return Pig.build(session, type, EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY)
    }

    override fun saddle(entity: Pig) {
        val item = entity.session.registries.item[org.libreblock.data.registries.identified.Namespaces.minecraft("saddle")]!!
        entity.equipment[EquipmentSlots.SADDLE] = ItemStack(item)
    }

    fun pigStartRiding() {
        val player = super.startRiding()

        assertNotNull(player.attachment.vehicle)
        assertNull(player.attachment.vehicle!!.primaryPassenger)
        assertEquals(player.attachment.vehicle!!.attachment.passengers, setOf(player))

        player.assertPosition(6.0, 5.0, 4.0)
        player.assertVelocity(0.0, 0.0, 0.0)

        player.attachment.vehicle!!.assertPosition(7.0, 6.0, 5.0)
        player.attachment.vehicle!!.assertVelocity(0.0, 0.0, 0.0)
    }

    fun pigFalling() {
        val player = super.falling()

        player.assertPosition(7.0, 6.2687499761581424, 5.0)
        player.assertVelocity(0.0, -0.0784000015258789, 0.0)

        player.attachment.vehicle!!.assertPosition(7.0, 6.0, 5.0)
        player.attachment.vehicle!!.assertVelocity(0.0, 0.0, 0.0)
    }

    fun pigWalking1() {
        val player = super.walking1()

        player.assertPosition(7.0, 6.2687499761581424, 5.0)
        player.assertVelocity(0.0, -0.0784000015258789, 0.017836000462502232)

        player.attachment.vehicle!!.assertPosition(7.0, 6.0, 5.0)
        player.attachment.vehicle!!.assertVelocity(0.0, 0.0, 0.0)
    }

    fun pigWalking2() {
        val player = super.walking2()

        player.assertPosition(7.0, 6.2687499761581424, 5.0)
        player.assertVelocity(0.0, -0.0784000015258789, 0.017836000462502232)

        player.attachment.vehicle!!.assertPosition(7.0, 6.0, 5.0)
        player.attachment.vehicle!!.assertVelocity(0.0, 0.0, 0.0)
    }

    fun pigWalkSideways1() {
        val player = super.walkSideways1()

        player.assertPosition(7.0, 6.2687499761581424, 5.0)
        player.assertVelocity(0.017836000462502232, -0.0784000015258789, 0.0)

        player.attachment.vehicle!!.assertPosition(7.0, 6.0, 5.0)
        player.attachment.vehicle!!.assertVelocity(0.0, 0.0, 0.0)
    }

    fun pigWalkSideways2() {
        val player = super.walkSideways2()

        player.assertPosition(7.0, 6.2687499761581424, 5.0)
        player.assertVelocity(0.01286934328058575, -0.0784000015258789, 0.01286934328058575)

        player.attachment.vehicle!!.assertPosition(7.0, 6.0, 5.0)
        player.attachment.vehicle!!.assertVelocity(0.0, 0.0, 0.0)
    }

    fun pigWalkUnsaddled() {
        val player = super.walkUnsaddled()

        player.assertPosition(7.0, 6.2687499761581424, 5.0)
        player.assertVelocity(0.0, -0.0784000015258789, 0.017836000462502232)

        player.attachment.vehicle!!.assertPosition(7.0, 6.0, 5.0)
        player.attachment.vehicle!!.assertVelocity(0.0, 0.0, 0.0)
    }

    fun pigJump1() {
        val player = super.jump1()

        player.assertPosition(7.0, 6.2687499761581424, 5.0)
        player.assertVelocity(0.0, -0.0784000015258789, 0.017836000462502232)

        player.attachment.vehicle!!.assertPosition(7.0, 6.0, 5.0)
        player.attachment.vehicle!!.assertVelocity(0.0, 0.0, 0.0)
    }

    fun pigJump2() {
        val player = super.jump2()

        player.assertPosition(7.0, 6.2687499761581424, 5.0)
        player.assertVelocity(0.0, -0.0784000015258789, 0.017836000462502232)

        player.attachment.vehicle!!.assertPosition(7.0, 6.0, 5.0)
        player.attachment.vehicle!!.assertVelocity(0.0, 0.0, 0.0)
    }


    private fun LocalPlayerEntity.addCarrotOnStick() {
        val stack = ItemStack(OnAStickItem.CarrotOnAStickItem())
        items.inventory[EquipmentSlots.MAIN_HAND] = stack
    }

    fun pigCarrotOnStick1() {
        val player = createPlayer(createSession(5))
        player.forceTeleport(Vec3d(6.0, 5.0, 4.0))
        val vehicle = player.session.createVehicle(true)
        vehicle.forceTeleport(Vec3d(7.0, 6.0, 5.0))

        player.attachment.vehicle = vehicle

        assertNull(vehicle.primaryPassenger)
        player.addCarrotOnStick()
        assertEquals(vehicle.primaryPassenger, player)

        player.ridingTick(10)

        player.assertPosition(7.0, 2.922479593746737, 5.239144914733586)
        player.assertVelocity(0.0, -0.0784000015258789, 0.0)

        player.attachment.vehicle!!.assertPosition(7.0, 2.653729617588595, 5.239144914733586)
        player.attachment.vehicle!!.assertVelocity(0.0, -0.7170746714356033, 0.034726961524363574)
    }

    fun pigCarrotOnStick2() {
        val player = createPlayer(createSession(5))
        player.session.world.fill(BlockPosition(-10, 4, -10), BlockPosition(10, 4, 10), IT.BLOCK_1)
        player.forceTeleport(Vec3d(6.0, 5.0, 4.0))
        val vehicle = player.session.createVehicle(true)
        vehicle.forceTeleport(Vec3d(7.0, 6.0, 5.0))

        player.attachment.vehicle = vehicle

        assertNull(vehicle.primaryPassenger)
        player.addCarrotOnStick()
        assertEquals(vehicle.primaryPassenger, player)

        player.ridingTick(20)


        player.assertPosition(7.0, 5.2687499761581424, 6.741648299685134)
        player.assertVelocity(0.0, -0.0784000015258789, 0.0)

        player.attachment.vehicle!!.assertPosition(7.0, 5.0, 6.741648299685134)
        player.attachment.vehicle!!.assertVelocity(0.0, -0.0784000015258789, 0.06763968060001617)
        player.attachment.vehicle!!.assertGround()
    }
}
