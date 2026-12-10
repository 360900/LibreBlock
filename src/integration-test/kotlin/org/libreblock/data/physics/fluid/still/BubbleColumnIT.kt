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

package org.libreblock.data.physics.fluid.still

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.cast.CastUtil.unsafeNull
import org.libreblock.data.entities.Poses
import org.libreblock.data.physics.PhysicsTestUtil
import org.libreblock.data.physics.PhysicsTestUtil.assertGround
import org.libreblock.data.physics.PhysicsTestUtil.assertPosition
import org.libreblock.data.physics.PhysicsTestUtil.assertVelocity
import org.libreblock.data.physics.PhysicsTestUtil.runTicks
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.types.fluid.water.BubbleColumnBlock
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["physics"], dependsOnGroups = ["block"])
class BubbleColumnIT {
    private var block: BubbleColumnBlock = unsafeNull()
    private val drag by lazy { bubbleColumn(5, true) }
    private val noDrag by lazy { bubbleColumn(5, false) }

    private fun bubbleColumn(height: Int, drag: Boolean): PlaySession {
        val session = SessionTestUtil.createSession(4)
        session.world.fill(BlockPosition(-10, 16, -10), BlockPosition(10, 15 + height, 10), block.states.withProperties(BlockProperties.BUBBLE_COLUMN_DRAG to drag))
        session.world.fill(BlockPosition(-10, 15, -10), BlockPosition(10, 15, 10), IT.BLOCK_1)

        return session
    }

    @Test(priority = -1)
    fun getWater() {
        this.block = IT.REGISTRIES.block[BubbleColumnBlock].unsafeCast()
    }

    fun bubbleColumnUp() {
        val player = PhysicsTestUtil.createPlayer(this.noDrag)
        player.forceTeleport(Vec3d(4.0, 17.0, 7.0))
        player.runTicks(4)
        player.assertPosition(4.0, 18.875, 7.0)
        player.assertVelocity(0.0, 1.0999999999999999, 0.0)
    }

    fun bubbleColumnUp2() {
        val player = PhysicsTestUtil.createPlayer(this.noDrag)
        player.forceTeleport(Vec3d(4.0, 17.0, 7.0))
        player.runTicks(10)
        player.assertPosition(4.0, 24.88059194759781, 7.0)
        player.assertVelocity(0.0, 0.7102882275304341, 0.0)
    }

    fun bubbleColumnUpForward() {
        val player = PhysicsTestUtil.createPlayer(this.noDrag)
        player.forceTeleport(Vec3d(4.0, 17.0, 7.0))
        player.input = PlayerMovementInput(forward = true)
        player.runTicks(10)
        player.assertPosition(4.0, 24.88059194759781, 7.679885855605683)
        player.assertVelocity(0.0, 0.7102882275304341, 0.1019466362021526)
    }

    fun bubbleColumnUpForward2() {
        val player = PhysicsTestUtil.createPlayer(this.noDrag)
        player.forceTeleport(Vec3d(4.0, 17.0, 7.0))
        player.input = PlayerMovementInput(forward = true)
        player.runTicks(17)
        player.assertPosition(4.0, 27.971431678392538, 8.687634376872632)
        player.assertVelocity(0.0, 0.09967148118647645, 0.1484492953210131)
    }

    fun bubbleColumnUpSurface() {
        val player = PhysicsTestUtil.createPlayer(bubbleColumn(1, false))
        player.forceTeleport(Vec3d(4.0, 17.0, 7.0))
        player.runTicks(10)
        player.assertPosition(4.0, 17.039207617757032, 7.0)
        player.assertVelocity(0.0, 0.015369509390739446, 0.0)
    }

    fun bubbleColumnUpSurface2() {
        val player = PhysicsTestUtil.createPlayer(bubbleColumn(1, false))
        player.forceTeleport(Vec3d(4.0, 17.0, 7.0))
        player.runTicks(18)
        player.assertPosition(4.0, 17.327492526079666, 7.0)
        player.assertVelocity(0.0, -0.21759619548414627, 0.0)
    }

    fun bubbleColumnUpSurfaceForward() {
        val player = PhysicsTestUtil.createPlayer(bubbleColumn(1, false))
        player.forceTeleport(Vec3d(4.0, 17.0, 7.0))
        player.input = PlayerMovementInput(forward = true)
        player.runTicks(18)
        player.assertPosition(4.0, 17.327492526079666, 9.12125927324846)
        player.assertVelocity(0.0, -0.21759619548414627, 0.16188672002063723)
    }

    fun bubbleColumnStartSwimming() {
        val player = PhysicsTestUtil.createPlayer(this.drag)
        player.forceTeleport(Vec3d(4.0, 19.0, 7.0))
        player.input = PlayerMovementInput(forward = true, sprint = true)
        player.runTicks(10)
        player.assertPosition(4.0, 16.53625106345536, 7.799062161009752)
        player.assertVelocity(0.0, -0.3, 0.11413376498826718)
        assertEquals(player.pose, Poses.SWIMMING)
    }

    fun bubbleColumnContinueSwimming() {
        val player = PhysicsTestUtil.createPlayer(this.drag)
        player.forceTeleport(Vec3d(4.0, 19.0, 7.0))
        player.input = PlayerMovementInput(forward = true, sprint = true)
        player.runTicks(10)
        player.input = PlayerMovementInput()
        player.runTicks(1)
        player.assertPosition(4.0, 16.25425106345536, 7.91319592599802)
        player.assertVelocity(0.0, -0.3, 0.09130701335119425)
        assertEquals(player.pose, Poses.SWIMMING)
    }

    fun bubbleColumnDown() {
        val player = PhysicsTestUtil.createPlayer(this.drag)
        player.forceTeleport(Vec3d(4.0, 19.0, 7.0))
        player.runTicks(4)
        player.assertPosition(4.0, 18.154999999999998, 7.0)
        player.assertVelocity(0.0, -0.3, 0.0)
    }

    fun bubbleColumnDown2() {
        val player = PhysicsTestUtil.createPlayer(this.drag)
        player.forceTeleport(Vec3d(4.0, 19.0, 7.0))
        player.runTicks(10)
        player.assertPosition(4.0, 16.354999999999993, 7.0)
        player.assertVelocity(0.0, -0.3, 0.0)
    }

    fun bubbleColumnDown3() {
        val player = PhysicsTestUtil.createPlayer(this.drag)
        player.forceTeleport(Vec3d(4.0, 19.0, 7.0))
        player.runTicks(20)
        player.assertPosition(4.0, 16.0, 7.0)
        player.assertVelocity(0.0, -0.245, 0.0)
        player.assertGround()
    }

    fun bubbleColumnDown4() {
        val player = PhysicsTestUtil.createPlayer(this.drag)
        player.forceTeleport(Vec3d(4.0, 19.0, 7.0))
        player.runTicks(20)
        player.assertPosition(4.0, 16.0, 7.0)
        player.assertVelocity(0.0, -0.245, 0.0)
        player.assertGround()
    }

    fun bubbleColumnDownForward() {
        val player = PhysicsTestUtil.createPlayer(this.drag)
        player.forceTeleport(Vec3d(4.0, 19.0, 7.0))
        player.input = PlayerMovementInput(forward = true)
        player.runTicks(10)
        player.assertPosition(4.0, 16.354999999999993, 7.630090695438521)
        player.assertVelocity(0.0, -0.3, 0.06998186785731764)
        player.assertGround(false)
    }

    fun bubbleColumnDownForward2() {
        val player = PhysicsTestUtil.createPlayer(this.drag)
        player.forceTeleport(Vec3d(4.0, 19.0, 7.0))
        player.input = PlayerMovementInput(forward = true)
        player.runTicks(19)
        player.assertPosition(4.0, 16.0, 8.475649371879049)
        player.assertVelocity(0.0, -0.125, 0.07727014213943671)
        player.assertGround()
    }
}
