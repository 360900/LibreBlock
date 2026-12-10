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

package org.libreblock.data.physics

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.player.local.Abilities
import org.libreblock.data.physics.PhysicsTestUtil.assertPosition
import org.libreblock.data.physics.PhysicsTestUtil.assertVelocity
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.data.physics.PhysicsTestUtil.runTicks
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.annotations.Test

@Test(groups = ["physics"], dependsOnGroups = ["block"])
class SpectatorTest {

    fun spectatorTest1() {
        val player = createPlayer(createSession(2))
        player.forceTeleport(Vec3d(0.0, 5.0, 0.0))
        player.input = PlayerMovementInput(forward = true)
        player.runTicks(1)
        player.assertPosition(0.0, 5.0, 0.01959999994337558, 1)
        player.assertVelocity(0.0, -0.0784000015258789, 0.017836000462502232, 1)
    }

    fun spectatorTest2() {
        val player = createPlayer(createSession(2))
        player.forceTeleport(Vec3d(12.0, 5.0, 12.0))
        player.input = PlayerMovementInput(forward = true)
        player.runTicks(10)
        player.assertPosition(12.0, 1.6537296175885952, 12.833287203024394, 10)
        player.assertVelocity(0.0, -0.7170746714356033, 0.1210041730153868, 10)
    }

    fun spectatorTest3() {
        val player = createPlayer(createSession(2))
        player.forceTeleport(Vec3d(12.0, 5.0, 12.0))
        player.input = PlayerMovementInput(forward = true, left = true)
        player.forceRotate(EntityRotation(12.0f, 60.0f))
        player.runTicks(10)
        player.assertPosition(12.463070855785285, 1.6537296175885952, 12.713136439801879, 10)
        player.assertVelocity(0.06724392952208254, -0.7170746714356033, 0.10355671469832624, 10)
    }

    fun spectatorTest4() {
        val player = createPlayer(createSession(2))
        player.forceTeleport(Vec3d(12.0, 5.0, -19.0))
        player.input = PlayerMovementInput(forward = true, right = true)
        player.forceRotate(EntityRotation(12.0f, 60.0f))
        player.runTicks(100)
        player.assertPosition(-4.753344443901598, -216.99353744489684, -8.121316600988113, 100)
        player.assertVelocity(-0.16958919520027924, -3.40013363788066, 0.11012172337617226, 100)
    }

    fun spectatorTest5() {
        val player = createPlayer(createSession(2))
        player.forceTeleport(Vec3d(12.0, 5.0, -19.0))
        player.input = PlayerMovementInput(forward = true, right = true)
        player.abilities = Abilities(flying = true)
        player.forceRotate(EntityRotation(12.0f, 60.0f))
        player.runTicks(100)
        player.assertPosition(-29.883362670030806, 5.0, 8.196709510686086, 100)
        player.assertVelocity(-0.42397300379492286, 0.0, 0.27530431869631544, 100)
    }
}
