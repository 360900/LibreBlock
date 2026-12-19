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

package org.libreblock.data.physics.spec

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.test.IT
import org.testng.Assert.assertEquals

object MovementSpecUtil {
    const val FLOOR = 64.0

    fun world(floor: BlockState? = IT.BLOCK_1): PlaySession {
        val session = createSession(2)
        if (floor != null) session.world.fill(BlockPosition(-32, 63, -32), BlockPosition(47, 63, 47), floor)
        return session
    }

    fun PlaySession.state(name: String): BlockState = registries.block[minecraft(name)]!!.states.default

    fun PlaySession.tag(tag: ResourceLocation, vararg blocks: String) {
        tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(mapOf(tag to Tag(blocks.map { state(it).block }.toSet())))))
    }

    operator fun PlaySession.set(x: Int, y: Int, z: Int, state: BlockState?) {
        world[BlockPosition(x, y, z)] = state
    }

    fun PlaySession.spawn(x: Double = 0.5, y: Double = FLOOR, z: Double = 0.5, velocity: Vec3d = Vec3d.EMPTY, onGround: Boolean = false, input: PlayerMovementInput = PlayerMovementInput(), yaw: Float = 0.0f, pitch: Float = 0.0f): LocalPlayerEntity {
        val player = createPlayer(this)
        player.forceTeleport(Vec3d(x, y, z))
        player.forceRotate(EntityRotation(yaw, pitch))
        player.physics().velocity.put(velocity)
        player.physics().onGround = onGround
        player.input = input
        player.healthCondition = player.healthCondition.copy(hunger = 20)
        return player
    }

    fun LocalPlayerEntity.tick(count: Int = 1) {
        for (i in 0 until count) {
            forceTick()
            physics().sendMovement()
        }
    }

    fun LocalPlayerEntity.position(x: Double, y: Double, z: Double, margin: Double = 1.0E-6) {
        val position = physics.position
        assertEquals(position.x, x, margin, "x of $position")
        assertEquals(position.y, y, margin, "y of $position")
        assertEquals(position.z, z, margin, "z of $position")
    }

    fun LocalPlayerEntity.velocity(x: Double, y: Double, z: Double, margin: Double = 1.0E-6) {
        val velocity = physics.velocity
        assertEquals(velocity.x, x, margin, "vx of $velocity")
        assertEquals(velocity.y, y, margin, "vy of $velocity")
        assertEquals(velocity.z, z, margin, "vz of $velocity")
    }

    fun LocalPlayerEntity.ground(expected: Boolean) = assertEquals(physics.onGround, expected, "on ground")

    fun PlaySession.packets(): List<C2SPacket> {
        val network = connection as TestNetwork
        val packets = ArrayList<C2SPacket>()
        while (true) packets += network.take() ?: break
        return packets
    }
}
