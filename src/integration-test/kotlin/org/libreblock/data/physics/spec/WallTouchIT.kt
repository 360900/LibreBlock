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
import org.libreblock.data.Axes
import org.libreblock.data.direction.Directions
import org.libreblock.data.physics.spec.MovementSpecUtil.spawn
import org.libreblock.data.physics.spec.MovementSpecUtil.state
import org.libreblock.data.physics.spec.MovementSpecUtil.tick
import org.libreblock.data.physics.spec.MovementSpecUtil.world
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** The box of a player at a wall may be a rounding error inside of it. */
@Test(groups = ["physics"], dependsOnGroups = ["block"])
class WallTouchIT {
    private val jump = PlayerMovementInput(forward = true, jump = true)

    fun `a player jumps at a wall and stays outside`() {
        val session = world()
        session.world.fill(BlockPosition(-1, 64, -2), BlockPosition(-1, 70, 2), IT.BLOCK_1)
        val player = session.spawn(x = TOUCHING, onGround = true, input = jump, yaw = 90.0f)
        repeat(30) {
            player.tick()
            assertEquals(player.physics.position.x, TOUCHING, 1.0E-6, "tick $it")
        }
    }

    fun `no way into a wall from anywhere`() {
        for (plane in intArrayOf(-8, -1, 0, 1, 2, 4, 5)) {
            val session = world()
            session.world.fill(BlockPosition(plane - 1, 64, -2), BlockPosition(plane - 1, 70, 2), IT.BLOCK_1)
            for (start in 0 until 20) {
                val player = session.spawn(x = plane + 0.31 + start * 0.0371, onGround = true, input = jump, yaw = 90.0f)
                repeat(25) {
                    player.tick()
                    val inside = plane + TOUCHING - player.physics.position.x
                    assertEquals(maxOf(inside, 0.0), 0.0, 1.0E-6, "wall at $plane, start $start, tick $it")
                }
            }
        }
    }

    /** Walks to positive x or z; the way from the player's start on that axis is [start], from the middle of the block on the other. */
    private fun PlaySession.walk(axis: Axes, start: Double, y: Double, input: PlayerMovementInput, speed: Double = 0.0) = when (axis) {
        Axes.X -> spawn(x = start, y = y, velocity = Vec3d(speed, 0.0, 0.0), onGround = true, input = input, yaw = -90.0f)
        else -> spawn(z = start, y = y, velocity = Vec3d(0.0, 0.0, speed), onGround = true, input = input)
    }

    /** Measured on a 26.4 server with armor stands, on both sides of a block at several places. */
    fun `a foot on a ledge by up to 1e-7 does not hold a player`() {
        for (axis in listOf(Axes.X, Axes.Z)) for (side in listOf(-1, 1)) for ((foot, holds) in listOf(0.0 to false, 5.0E-8 to false, 9.99E-8 to false, 1.001E-7 to true, 2.0E-7 to true)) {
            val session = world(floor = null)
            session.world[BlockPosition(0, 64, 0)] = IT.BLOCK_1
            val edge = if (side < 0) 0.0 else 1.0
            val player = session.walk(axis, edge + side * (TOUCHING - foot), 65.0, PlayerMovementInput())
            player.tick(5)
            assertEquals(player.physics.position.y == 65.0, holds, "$axis $side $foot: ${player.physics.position}")
            assertEquals(player.physics.onGround, holds, "$axis $side $foot")
        }
    }

    /** The box is 0.05 blocks inside of the near rim, which lets it go; the rim on the other side still stops it. */
    fun `a player inside of one rim of a cauldron is stopped by the other`() {
        for (axis in listOf(Axes.X, Axes.Z)) for (input in listOf(PlayerMovementInput(forward = true), jump)) {
            val session = world()
            session.world[BlockPosition(0, 64, 0)] = session.state("cauldron")
            val player = session.walk(axis, 0.375, 64.25, input, speed = 0.3)
            var top = 0.0
            for (tick in 0 until 30) {
                player.tick()
                if (player.physics.position.y >= 65.0) break // jumped over the rim
                top = maxOf(top, player.physics.position[axis])
            }
            assertEquals(top, 0.575, 1.0E-6, "$axis $input")
        }
    }

    /** The box is 0.15 blocks inside of the high half of the stairs, and stands on the low one. */
    fun `a player inside of one half of stairs still stands on the other and steps up from it`() {
        for ((axis, facing) in listOf(Axes.X to Directions.WEST, Axes.Z to Directions.NORTH)) {
            val session = world()
            session.world[BlockPosition(0, 64, 0)] = session.state("oak_stairs").withProperties(BlockProperties.FACING to facing)
            val (first, last) = if (axis == Axes.X) BlockPosition(1, 64, 0) to BlockPosition(4, 64, 0) else BlockPosition(0, 64, 1) to BlockPosition(0, 64, 4)
            session.world.fill(first, last, IT.BLOCK_1)

            val standing = session.walk(axis, 0.65, 64.5, PlayerMovementInput())
            standing.tick(10)
            assertEquals(standing.physics.position.y, 64.5, "$axis")

            val jumping = session.walk(axis, 0.65, 64.5, PlayerMovementInput(jump = true))
            jumping.tick(8)
            assertTrue(jumping.physics.position.y > 65.0, "$axis")
            jumping.input = PlayerMovementInput()
            jumping.tick(20)
            assertEquals(jumping.physics.position.y, 65.0, "$axis") // came down on the high one

            val walking = session.walk(axis, 0.65, 64.5, PlayerMovementInput(forward = true))
            walking.tick(8)
            assertEquals(walking.physics.position.y, 65.0, "$axis")
            assertTrue(walking.physics.position[axis] > 1.3, "$axis")
        }
    }

    /** Both halves are in the way, only the low one lets the player go. */
    fun `no way through stairs from inside of their low half`() {
        for ((axis, facing) in listOf(Axes.X to Directions.EAST, Axes.Z to Directions.SOUTH)) {
            val session = world()
            session.world[BlockPosition(1, 64, 0)] = session.state("oak_stairs").withProperties(BlockProperties.FACING to facing)
            session.world[BlockPosition(0, 64, 1)] = session.state("oak_stairs").withProperties(BlockProperties.FACING to facing)
            val player = session.walk(axis, 0.75, 64.0, PlayerMovementInput(forward = true))
            player.tick(20)
            assertEquals(player.physics.position[axis], 1.2, 1.0E-6, "$axis")
        }
    }

    private companion object {
        /** Half of the player's width beside the plane 0, as the server of 1.20.4 had it. */
        const val TOUCHING = 0.30000001192092884
    }
}
