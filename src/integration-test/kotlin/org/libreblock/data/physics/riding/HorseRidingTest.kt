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
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.animal.horse.AbstractHorse
import org.libreblock.data.entities.entities.animal.horse.Horse
import org.libreblock.data.physics.PhysicsTestUtil.assertGround
import org.libreblock.data.physics.PhysicsTestUtil.assertPosition
import org.libreblock.data.physics.PhysicsTestUtil.assertVelocity
import org.libreblock.protocol.network.session.play.PlaySession
import org.testng.Assert.*
import org.testng.annotations.Test

@Test(groups = ["physics"], dependsOnGroups = ["block"])
class HorseRidingTest : AbstractRidingTest<Horse>() {


    override fun constructVehicle(session: PlaySession): Entity {
        val type = session.registries.entityType[Horse]!!
        return Horse.build(session, type, EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY)
    }

    override fun saddle(entity: Horse) {
        val item = entity.session.registries.item[org.libreblock.data.registries.identified.Namespaces.minecraft("saddle")]!!
        entity.equipment[org.libreblock.data.container.equipment.EquipmentSlots.SADDLE] = org.libreblock.data.container.stack.ItemStack(item)
    }

    fun horseStartRiding() {
        val player = super.startRiding()

        assertNotNull(player.attachment.vehicle)
        assertNull(player.attachment.vehicle!!.primaryPassenger)
        assertEquals(player.attachment.vehicle!!.attachment.passengers, setOf(player))

        player.assertPosition(6.0, 5.0, 4.0)
        player.assertVelocity(0.0, 0.0, 0.0)

        player.attachment.vehicle!!.assertPosition(7.0, 6.0, 5.0)
        player.attachment.vehicle!!.assertVelocity(0.0, 0.0, 0.0)
    }

    fun horseFalling() {
        val player = super.falling()

        player.assertPosition(7.0, 3.4974796414304534, 5.0)
        player.assertVelocity(0.0, -0.0784000015258789, 0.0)

        player.attachment.vehicle!!.assertPosition(7.0, 2.653729617588595, 5.0)
        player.attachment.vehicle!!.assertVelocity(0.0, -0.7170746714356033, 0.0)
    }

    fun horseWalking1() {
        val player = super.walking1()

        player.assertPosition(7.0, 3.4974796414304534, 5.7878550203726915)
        player.assertVelocity(0.0, -0.0784000015258789, 0.017836000462502232)

        player.attachment.vehicle!!.assertPosition(7.0, 2.653729617588595, 5.7878550203726915)
        player.attachment.vehicle!!.assertVelocity(0.0, -0.7170746714356033, 0.12754306414832295)
    }

    fun horseWalking2() {
        val player = super.walking2()

        player.assertPosition(7.0, 5.843750023841858, 9.267039493662717)
        player.assertVelocity(0.0, -0.0784000015258789, 0.017836000462502232)

        player.attachment.vehicle!!.assertPosition(7.0, 5.0, 9.267039493662717)
        player.attachment.vehicle!!.assertVelocity(0.0, -0.0784000015258789, 0.2644007574715392)
        player.attachment.vehicle!!.assertGround()
    }

    fun horseWalkSideways1() {
        val player = super.walkSideways1()

        player.assertPosition(8.409425974418662, 5.843750023841858, 5.0)
        player.assertVelocity(0.017836000462502232, -0.0784000015258789, 0.0)

        player.attachment.vehicle!!.assertPosition(8.409425974418662, 5.0, 5.0)
        player.attachment.vehicle!!.assertVelocity(0.13018890781416426, -0.0784000015258789, 0.0)
        player.attachment.vehicle!!.assertGround()
    }

    fun horseWalkSideways2() {
        val player = super.walkSideways2()

        player.assertPosition(8.714351556821956, 5.843750023841858, 8.428703113643913)
        player.assertVelocity(0.01286934328058575, -0.0784000015258789, 0.01286934328058575)

        player.attachment.vehicle!!.assertPosition(8.714351556821956, 5.0, 8.428703113643913)
        player.attachment.vehicle!!.assertVelocity(0.09551563542841028, -0.0784000015258789, 0.19103127085682056)
        player.attachment.vehicle!!.assertGround()
    }

    fun horseWalkUnsaddled() {
        val player = super.walkUnsaddled()

        player.assertPosition(7.0, 6.843750023841858, 5.0)
        player.assertVelocity(0.0, -0.0784000015258789, 0.017836000462502232)

        player.attachment.vehicle!!.assertPosition(7.0, 6.0, 5.0)
        player.attachment.vehicle!!.assertVelocity(0.0, 0.0, 0.0)
    }

    fun horseJump1() {
        val player = super.jump1()
        val horse = player.attachment.vehicle!! as Horse

        assertEquals(horse.physics().jumpPending, 0.4f + 0.4f * 82 / 90.0f)
        assertTrue(horse.isRearing)

        player.assertPosition(7.0, 5.843750023841858, 11.208201386210446)
        player.assertVelocity(0.0, -0.0784000015258789, 0.017836000462502232)

        horse.assertPosition(7.0, 5.0, 11.208201386210446)
        horse.assertVelocity(0.0, -0.0784000015258789, 0.26511337516319705)
        horse.assertGround()
    }

    fun horseJump2() {
        val player = super.jump2()
        val horse = player.attachment.vehicle!! as Horse
        // physics/vehicles 26 leaves open whether 0.4 × multiplier is a single or double product; the two differ by below 1e-8
        val margin = 1.0E-8

        assertEquals(horse.physics().jumpPending, 0.0f)
        assertEquals(player.physics.position.y, 6.892370071186755, 0.0)
        assertEquals(player.physics.position.z, 12.13874215946817, margin)
        player.assertVelocity(0.0, -0.0784000015258789, 0.017836000462502232)

        assertEquals(horse.physics.position.x, 7.0, 0.0)
        assertEquals(horse.physics.position.y, 5.9811200446626875, 0.0)
        assertEquals(horse.physics.position.z, 12.453742171985146, margin)
        assertEquals(horse.physics.velocity.y, 0.35868874405227313, 0.0)
        assertEquals(horse.physics.velocity.z, 0.41327616974963116, margin)
        horse.assertGround(false)
    }
}
