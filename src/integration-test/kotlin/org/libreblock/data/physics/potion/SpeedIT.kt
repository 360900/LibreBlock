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

package org.libreblock.data.physics.potion

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.physics.PhysicsTestUtil.applySlowness
import org.libreblock.data.physics.PhysicsTestUtil.applySpeed
import org.libreblock.data.physics.PhysicsTestUtil.assertGround
import org.libreblock.data.physics.PhysicsTestUtil.assertPosition
import org.libreblock.data.physics.PhysicsTestUtil.assertVelocity
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.data.physics.PhysicsTestUtil.runTicks
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.test.IT
import org.testng.annotations.Test

@Test(groups = ["physics"], dependsOnGroups = ["block"])
class SpeedIT {
    private val session by lazy {
        val session = createSession(5)
        session.world.fill(BlockPosition(-20, 0, -20), BlockPosition(20, 0, 20), IT.BLOCK_1)

        return@lazy session
    }

    fun speedWalk1() {
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(-10.0, 1.0, -11.0))
        player.applySpeed(1)
        player.input = PlayerMovementInput(forward = true)
        player.runTicks(10)
        player.assertPosition(-10.0, 1.0, -8.811469675062929)
        player.assertVelocity(0.0, -0.0784000015258789, 0.16396849920155476)
        player.assertGround(true)
    }

    fun speedWalk2() {
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(-10.0, 1.0, -11.0))
        player.applySpeed(2)
        player.input = PlayerMovementInput(forward = true)
        player.runTicks(10)
        player.assertPosition(-10.0, 1.0, -8.517605441930291)
        player.assertVelocity(0.0, -0.0784000015258789, 0.18735412633674173)
        player.assertGround(true)
    }

    fun speedWalk3() {
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(-10.0, 1.0, -11.0))
        player.applySpeed(3)
        player.input = PlayerMovementInput(forward = true)
        player.runTicks(10)
        player.assertPosition(-10.0, 1.0, -8.223740989851695)
        player.assertVelocity(0.0, -0.0784000015258789, 0.21073977089558227)
        player.assertGround(true)
    }

    fun speedWalk4() {
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(-10.0, 1.0, -11.0))
        player.applySpeed(1)
        player.input = PlayerMovementInput(forward = true, left = true)
        player.runTicks(50)
        player.assertPosition(0.29948616018284313, 1.0, -0.7005138398171573)
        player.assertVelocity(0.1190556288272854, -0.0784000015258789, 0.1190556288272854)
        player.assertGround(true)
    }

    fun slownessWalk1() {
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(-10.0, 1.0, -11.0))
        player.applySlowness(1)
        player.input = PlayerMovementInput(forward = true)
        player.runTicks(10)
        player.assertPosition(-10.0, 1.0, -9.839994709973121)
        player.assertVelocity(0.0, -0.0784000015258789, 0.08211878680474685)
        player.assertGround(true)
    }

    fun slownessWalk2() {
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(-10.0, 1.0, -11.0))
        player.applySlowness(2)
        player.input = PlayerMovementInput(forward = true)
        player.runTicks(10)
        player.assertPosition(-10.0, 1.0, -10.06039293955909)
        player.assertVelocity(0.0, -0.0784000015258789, 0.06457956209744323)
        player.assertGround(true)
    }

    fun slownessWalk3() {
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(-10.0, 1.0, -11.0))
        player.applySlowness(3)
        player.input = PlayerMovementInput(forward = true)
        player.runTicks(10)
        player.assertPosition(-10.0, 1.0, -10.28079116914506)
        player.assertVelocity(0.0, -0.0784000015258789, 0.04704033739013962)
        player.assertGround(true)
    }

    fun slownessWalk4() {
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(-10.0, 1.0, -11.0))
        player.applySlowness(1)
        player.input = PlayerMovementInput(forward = true, left = true)
        player.runTicks(50)
        player.assertPosition(-4.802609133646438, 1.0, -5.8026091336464365)
        player.assertVelocity(0.05952781441364569, -0.0784000015258789, 0.05952781441364569)
        player.assertGround(true)
    }

    fun speedRotated1() {
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(-10.0, 1.0, -11.0))
        player.applySpeed(1)
        player.input = PlayerMovementInput(forward = true)
        player.forceRotate(EntityRotation(79.0f, 4.0f))
        player.runTicks(50)
        player.assertPosition(-22.8669903299465, -4.68838879282739, -8.499536310497865)
        player.assertVelocity(-0.18299817637535587, -0.9054323524772837, 0.03556234080682531)
        player.assertGround(false)
    }

    fun speedJump1() {
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(-10.0, 1.0, -11.0))
        player.applySpeed(1)
        player.input = PlayerMovementInput(forward = true, jump = true)
        player.forceRotate(EntityRotation(12.0f, 4.0f))
        player.runTicks(50)
        player.assertPosition(-11.96718300468534, 1.0, -1.7471673442578959)
        player.assertVelocity(-0.03979005859288662, -0.0784000015258789, 0.18715633097950807)
        player.assertGround(true)
    }

    fun speedJump3() {
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(-10.0, 1.0, -11.0))
        player.applySpeed(3)
        player.input = PlayerMovementInput(forward = true, jump = true)
        player.forceRotate(EntityRotation(54.0f, 4.0f))
        player.runTicks(37)
        player.assertPosition(-15.918122160371535, 1.1212968405391892, -6.699885747361271)
        player.assertVelocity(-0.16172720012853317, -0.4448259643949201, 0.11751116645899087)
        player.assertGround(false)
    }

    fun speedSprintJump1() {
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(-10.0, 1.0, -11.0))
        player.applySpeed(3)
        player.input = PlayerMovementInput(forward = true, jump = true, sprint = true)
        player.forceRotate(EntityRotation(54.0f, 4.0f))
        player.runTicks(33)
        player.assertPosition(-19.234417875076357, 2.176759275064237, -4.290261486290512)
        player.assertVelocity(-0.27283228475676913, -0.15233518685055708, 0.1982402477005177)
        player.assertGround(false)
    }
}
