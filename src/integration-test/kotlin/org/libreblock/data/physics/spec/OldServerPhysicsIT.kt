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
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.physics.spec.MovementSpecUtil.packets
import org.libreblock.data.physics.spec.MovementSpecUtil.spawn
import org.libreblock.data.physics.spec.MovementSpecUtil.state
import org.libreblock.data.physics.spec.MovementSpecUtil.tick
import org.libreblock.data.physics.spec.MovementSpecUtil.world
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.survival.BlockSurvival.with
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.physics.entities.vehicle.boat.BoatPhysics
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.packets.c2s.play.entity.move.vehicle.MoveVehicleC2SP
import org.libreblock.protocol.via.ViaTranslation
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** What older servers check differently; measured against 1.8.9 and 1.12.2, which push the player back otherwise. */
@Test(groups = ["physics"], dependsOnGroups = ["block"])
class OldServerPhysicsIT {
    private fun session(protocol: Int) = world().apply { (connection as TestNetwork).serverProtocol = protocol }

    /** A floor and a ceiling over it from z = 2 to 8 that leave a passage of [height] blocks; the player on the floor. */
    private fun passage(protocol: Int, height: Double, z: Double, input: PlayerMovementInput): LocalPlayerEntity {
        val session = session(protocol)
        val low = height * 8 % 1.0 != 0.0 // below trapdoors, 3/16 blocks lower
        val floor = (if (low) 1.8125 else 2.0) - height
        if (floor > 0.0) session.world.fill(BlockPosition(-2, 64, -2), BlockPosition(2, 64, 8), session.state("snow").with("layers", (floor * 8).toInt() + 1)!!)
        val ceiling = if (low) session.state("oak_trapdoor").with("half", "top")!! else IT.BLOCK_1
        val y = if (low) 65 else 66
        session.world.fill(BlockPosition(-2, y, 2), BlockPosition(2, y, 8), ceiling)
        return session.spawn(y = 64.0 + floor, z = z, onGround = true, input = input)
    }

    private val heights = listOf(1.5, 1.5625, 1.625, 1.6875, 1.75, 1.8125)

    /** Heights measured with a bare player that only sends its place, see [ViaTranslation.playerHeight]. */
    private val sneaking = mapOf(V1_8_9 to 1.75, V1_9_4 to 1.625, V1_12_2 to 1.625, V1_16_5 to 1.5, CURRENT to 1.5)

    fun `a sneaking player passes below the ceilings the server allows`() {
        for ((protocol, lowest) in sneaking) for (height in heights) {
            val player = passage(protocol, height, 0.5, PlayerMovementInput(forward = true, sneak = true))
            player.tick(50)
            val z = player.physics.position.z
            if (height >= lowest) assertTrue(z > 3.0, "$protocol $height: $z") else assertEquals(z, 1.7, 1.0E-5, "$protocol $height")
        }
    }

    fun `an upright player passes below the ceilings the server allows`() {
        for ((protocol, lowest) in mapOf(V1_8_9 to 1.75, V1_9_4 to 1.75, V1_12_2 to 1.75, V1_13_2 to 1.8125, V1_16_5 to 1.8125, CURRENT to 1.8125)) for (height in heights) {
            val player = passage(protocol, height, 0.5, PlayerMovementInput(forward = true))
            player.tick(40)
            val z = player.physics.position.z
            if (height >= lowest) assertTrue(z > 3.0, "$protocol $height: $z") else assertEquals(z, 1.7, 1.0E-5, "$protocol $height")
            if (height >= lowest) assertEquals(player.pose, Poses.STANDING, "$protocol $height")
        }
    }

    /** The highest place of the feet over the floor in a jump under a ceiling at [height]. */
    private fun jump(protocol: Int, height: Double): Double {
        val player = passage(protocol, height, 5.5, PlayerMovementInput(jump = true))
        val floor = player.physics.position.y
        return (0 until 12).maxOf { player.tick(); player.physics.position.y - floor }
    }

    fun `a jump under a ceiling rises as high as today`() {
        for (protocol in intArrayOf(V1_8_9, V1_12_2, CURRENT)) {
            assertEquals(jump(protocol, 2.0), 0.2, 1.0E-6, "$protocol")
            assertEquals(jump(protocol, 1.8125), 0.0125, 1.0E-6, "$protocol")
        }
        for (protocol in intArrayOf(V1_8_9, V1_12_2)) assertEquals(jump(protocol, 1.75), 0.0125, 1.0E-6, "$protocol")
    }

    /** From a room of two blocks into a gap over a half step, as low as the server allows. */
    fun `an upright player steps up into a low gap`() {
        for (protocol in intArrayOf(V1_8_9, V1_12_2)) {
            val session = session(protocol)
            session.world.fill(BlockPosition(-2, 64, 2), BlockPosition(2, 64, 8), session.state("snow").with("layers", 3)!!)
            session.world.fill(BlockPosition(-2, 66, -2), BlockPosition(2, 66, 8), IT.BLOCK_1)
            val player = session.spawn(onGround = true, input = PlayerMovementInput(forward = true))
            player.tick(40)
            assertTrue(player.physics.position.z > 3.0, "$protocol")
            assertEquals(player.physics.position.y, 64.25, 1.0E-9)
        }
    }

    /** In the middle of the gap, then out of it: upright at once where that fits, else when it is over. */
    fun `a player who stops sneaking in a low gap walks out of it`() {
        for ((protocol, height, fits) in listOf(Triple(V1_8_9, 1.75, true), Triple(V1_12_2, 1.75, true), Triple(V1_12_2, 1.625, false), Triple(CURRENT, 1.75, false))) {
            val player = passage(protocol, height, 5.5, PlayerMovementInput(sneak = true))
            player.tick(5)
            assertEquals(player.pose, Poses.SNEAKING, "$protocol $height")
            val floor = player.physics.position.y
            player.input = PlayerMovementInput(forward = true)
            player.tick(2)
            assertEquals(player.pose, if (fits) Poses.STANDING else Poses.SNEAKING, "$protocol $height")
            assertEquals(player.physics.position.y, floor, "$protocol $height")
            player.tick(60)
            assertTrue(player.physics.position.z > 9.5, "$protocol $height: ${player.physics.position.z}")
            assertEquals(player.pose, Poses.STANDING, "$protocol $height")
        }
    }

    /** A swimmer is taller than a sneaking player there and may not fit. */
    fun `a player can crouch wherever the crouch fits`() {
        for ((protocol, lowest) in sneaking) for (height in heights.filter { it >= lowest && it < 1.8 }) {
            val player = passage(protocol, height, 5.5, PlayerMovementInput(sneak = true))
            player.tick(2)
            assertEquals(player.pose, Poses.SNEAKING, "$protocol $height")
        }
    }

    fun `a swimmer passes below the ceilings the server allows`() {
        for ((protocol, lowest) in mapOf(V1_8_9 to 1.75, V1_12_2 to 1.75, V1_16_5 to 0.6, CURRENT to 0.6)) for (height in heights) {
            val player = passage(protocol, height, 5.5, PlayerMovementInput())
            assertEquals(player.physics().wouldPoseCollide(Poses.SWIMMING), height < lowest, "$protocol $height")
        }
    }

    fun `sizes of the poses`() {
        fun height(protocol: Int, pose: Poses) = session(protocol).spawn().getDimensions(pose)!!.y
        assertEquals(listOf(V1_8_9, V1_12_2, V1_16_5, CURRENT).map { height(it, Poses.SNEAKING) }, listOf(1.7375f, 1.5875f, 1.5f, 1.5f))
        assertEquals(listOf(V1_8_9, V1_12_2, V1_16_5, CURRENT).map { height(it, Poses.SWIMMING) }, listOf(1.7375f, 1.7375f, 0.6f, 0.6f))
        assertEquals(listOf(V1_8_9, V1_12_2, V1_16_5, CURRENT).map { height(it, Poses.STANDING) }, listOf(1.7375f, 1.7375f, 1.8f, 1.8f))
        for (protocol in intArrayOf(V1_8_9, V1_12_2, V1_16_5, CURRENT)) {
            assertEquals(height(protocol, Poses.ELYTRA_FLYING), 0.6f)
        }
    }

    private fun boatPackets(protocol: Int): Int {
        val session = session(protocol)
        val player = session.spawn(input = PlayerMovementInput(forward = true))
        if (session.registries.entityType[minecraft("oak_boat")] == null) session.registries.parent = CreativeTestUtil.vanilla
        val boat = session.registries.entityType[minecraft("oak_boat")]!!.build(session, Vec3d(0.5, 64.0, 0.5), EntityRotation.EMPTY, EntityData(session), null)!!
        boat.init()
        session.world.entities.add(50, null, boat)
        player.attachment.mount(boat)
        session.packets()
        repeat(10) {
            boat.forceTick()
            player.tickRiding()
            player.physics().sendMovement()
        }
        val sent = session.packets().filterIsInstance<MoveVehicleC2SP>().size
        assertEquals(boat.isLocallyAuthoritative, sent > 0)
        boat.move(null, EntityRotation(90.0f, 0.0f), true)
        repeat(4) { boat.forceTick() }
        assertEquals(boat.physics.rotation.yaw == 90.0f, sent == 0, "turned by the server")
        return sent
    }

    fun `a server before 1_9 moves the boat itself`() {
        assertEquals(boatPackets(V1_8_9), 0)
        assertTrue(boatPackets(V1_12_2) > 0)
        assertTrue(boatPackets(CURRENT) > 0)
    }

    /** Where a player that falls on the middle of [block] rests above its floor. */
    private fun rest(protocol: Int, block: String): Double {
        val session = session(protocol)
        session.world[BlockPosition(0, 64, 0)] = session.state(block)
        val player = session.spawn(y = 66.0)
        player.tick(40)
        return player.physics.position.y - 64.0
    }

    fun `a player rests where an older server has the top of the block`() {
        fun rests(block: String) = intArrayOf(V1_8_9, V1_9_4, V1_12_2, V1_16_5, CURRENT).map { rest(it, block) }
        assertEquals(rests("cauldron"), listOf(0.3125, 0.3125, 0.3125, 0.25, 0.25))
        assertEquals(rests("hopper"), listOf(0.625, 0.625, 0.625, 0.6875, 0.6875))
        assertEquals(rests("farmland"), listOf(1.0, 1.0, 0.9375, 0.9375, 0.9375))
        assertEquals(rests("lily_pad"), listOf(0.015625, 0.09375, 0.09375, 0.09375, 0.09375))
        assertEquals(rests("anvil"), List(5) { 1.0 })
    }

    fun `a boat lands on the shape of the older server`() {
        fun lands(protocol: Int): Boolean {
            val session = session(protocol)
            session.world.fill(BlockPosition(-2, 64, -2), BlockPosition(2, 64, 2), session.state("farmland"))
            if (session.registries.entityType[minecraft("oak_boat")] == null) session.registries.parent = CreativeTestUtil.vanilla
            val boat = session.registries.entityType[minecraft("oak_boat")]!!.build(session, Vec3d(0.5, 65.0, 0.5), EntityRotation.EMPTY, EntityData(session), null)!!
            boat.init()
            return (boat.physics as BoatPhysics).getGroundFriction() > 0.0f
        }
        assertEquals(listOf(V1_8_9, V1_9_4, V1_12_2, CURRENT).map { lands(it) }, listOf(true, true, false, false))
    }

    /** Where a player stops that walks to positive x against an anvil at x = 2. */
    private fun anvil(protocol: Int, facing: Directions): Vec3d {
        val session = session(protocol)
        session.world[BlockPosition(2, 64, 0)] = session.state("anvil").withProperties(BlockProperties.FACING to facing)
        val player = session.spawn(onGround = true, input = PlayerMovementInput(forward = true), yaw = -90.0f)
        player.tick(30)
        return player.physics.position
    }

    fun `an anvil is one high box before 1_13`() {
        for ((protocol, side) in mapOf(V1_8_9 to 1.7, V1_9_4 to 1.825, V1_12_2 to 1.825)) {
            assertEquals(anvil(protocol, Directions.SOUTH).x, side, 1.0E-5)
            assertEquals(anvil(protocol, Directions.WEST).x, 1.7, 1.0E-5)
            assertEquals(anvil(protocol, Directions.SOUTH).y, 64.0)
        }
        assertEquals(anvil(V1_16_5, Directions.SOUTH).y, 64.25) // on its foot
        assertEquals(anvil(CURRENT, Directions.SOUTH).y, 64.25)
    }

    private companion object {
        const val V1_9_4 = 110
        const val V1_8_9 = 47
        const val V1_12_2 = 340
        const val V1_13_2 = 404
        const val V1_16_5 = 754
        const val CURRENT = 778
    }
}
