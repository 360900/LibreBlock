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
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.physics.spec.MovementSpecUtil.packets
import org.libreblock.data.physics.spec.MovementSpecUtil.set
import org.libreblock.data.physics.spec.MovementSpecUtil.spawn
import org.libreblock.data.physics.spec.MovementSpecUtil.state
import org.libreblock.data.physics.spec.MovementSpecUtil.tick
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.play.entity.EntityActionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.EntityActionC2SP.EntityActions
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["physics"])
class WorldBottomSpecIT {
    private val swim = PlayerMovementInput(forward = true, sprint = true)

    private fun bottom(water: Boolean = true): PlaySession {
        val session = createSession(2, dimension = DimensionProperties(minY = BOTTOM, height = 384))
        if (water) session.world.fill(BlockPosition(-16, BOTTOM, -16), BlockPosition(16, BOTTOM + 1, 16), session.state("water"))
        return session
    }

    private fun PlaySession.swimmer(): LocalPlayerEntity {
        val player = spawn(y = -63.9, input = swim, pitch = 90.0f)
        player.tick(3)
        assertTrue(player.isSwimming)
        assertEquals(player.pose, Poses.SWIMMING)
        player.forceTeleport(Vec3d(0.5, -63.9, 0.5))
        player.physics().velocity.put(Vec3d(0.0, -0.253731, 0.0))
        packets()
        return player
    }

    private fun LocalPlayerEntity.water() = physics().submersion[WaterFluid]
    private fun List<C2SPacket>.actions() = filterIsInstance<EntityActionC2SP>().map { it.action }

    fun `swimming out of the lower edge`() {
        val session = bottom()
        val player = session.swimmer()
        val rows = listOf(
            Row(0.9, true, -64.217164, -0.253731),
            Row(1.217164, true, -64.534328, -0.253731),
            Row(1.534328, true, -64.851492, -0.253731),
            Row(0.0, false, -65.105223, -0.327056),
            Row(2.105223, false, -65.432279, -0.266645),
            Row(2.432279, false, -65.698924, -0.213316),
            Row(2.698924, false, -65.912240, -0.170653),
            Row(0.0, false, -66.082893, -0.245640),
        )
        for ((index, row) in rows.withIndex()) {
            val tick = index + 1
            player.tick(1)
            assertEquals(player.water(), row.height, 1.0E-5, "height in tick $tick")
            assertEquals(player.physics().inWater, row.height > 0.0, "in water in tick $tick")
            assertEquals(player.isSwimming, row.swimming, "swimming in tick $tick")
            assertEquals(player.physics.position.y, row.y, 1.0E-5, "y after tick $tick")
            assertEquals(player.physics.velocity.y, row.velocity, 1.0E-5, "velocity after tick $tick")
            assertEquals(player.pose, if (tick < 4) Poses.SWIMMING else Poses.STANDING, "pose after tick $tick")
            assertFalse(player.physics.onGround)
            val actions = when (tick) {
                5 -> listOf(EntityActions.STOP_SPRINTING)
                6 -> listOf(EntityActions.START_SPRINTING)
                else -> emptyList()
            }
            assertEquals(session.packets().actions(), actions, "commands of tick $tick")
        }
        player.tick(20)
        assertFalse(player.physics().inWater)
        assertTrue(player.physics.position.y < -80.0)
    }

    fun `sprinting is not restarted without the sprint key`() {
        val session = bottom()
        val player = session.swimmer()
        player.input = PlayerMovementInput(forward = true)
        player.tick(3)
        assertTrue(player.isSwimming)
        player.tick(3)
        assertFalse(player.isSprinting)
        assertEquals(session.packets().actions(), listOf(EntityActions.STOP_SPRINTING))
    }

    fun `swimming does not start with the feet below the edge`() {
        val player = bottom().spawn(y = -64.3, input = swim)
        player.isSprinting = true
        player.pose = Poses.SWIMMING
        player.tick(1)
        assertTrue(player.physics().inWater)
        assertFalse(player.isSwimming)
    }

    fun `contact ends one box height below the edge`() {
        for ((pose, limit) in listOf(Poses.SWIMMING to -64.599, Poses.STANDING to -65.799)) {
            for ((y, contact) in listOf(limit + 0.0005 to true, limit - 0.0005 to false)) {
                val player = bottom().spawn(y = y)
                player.pose = pose
                player.forceTeleport(player.physics.position)
                player.physics().submersion.tick()
                assertEquals(player.physics().inWater, contact, "$pose at $y")
            }
        }
    }

    fun `eye is in water only at or above the edge`() {
        for ((pose, eye) in listOf(Poses.SWIMMING to 0.4f, Poses.STANDING to 1.62f)) {
            for ((offset, wet) in listOf(0.001 to true, -0.001 to false)) {
                val player = bottom().spawn(y = BOTTOM - eye + offset)
                player.pose = pose
                player.forceTeleport(player.physics.position)
                player.physics().submersion.tick()
                assertTrue(player.physics().inWater)
                assertEquals(player.physics().eyeInWater, wet, "$pose at $offset")
            }
        }
    }

    fun `jump key climbs while there is contact`() {
        val player = bottom().spawn(y = -65.0, input = PlayerMovementInput(jump = true))
        player.tick(1)
        assertEquals(player.physics.position.y, -64.96, 1.0E-6)
        assertEquals(player.physics.velocity.y, 0.027, 1.0E-6)
    }

    fun `falls on below the world`() {
        for (y in listOf(-70.0, -129.0, -2047.5, -3000.0)) {
            val player = bottom(false).spawn(y = y)
            player.tick(1)
            assertEquals(player.physics.position.y, y, 1.0E-6)
            assertEquals(player.physics.velocity.y, -0.0784, 1.0E-6)
            player.tick(40)
            assertTrue(player.physics.position.y < y - 20.0)
            assertFalse(player.physics.onGround)
        }
    }

    fun `a column that is not loaded does not fall below the edge`() {
        for ((y, velocity) in listOf(-60.0 to -0.098, -64.0 to 0.0, -70.0 to 0.0)) {
            val player = bottom(false).spawn(x = 1000.5, y = y)
            player.tick(1)
            assertEquals(player.physics.velocity.y, velocity, 1.0E-6, "at $y")
        }
    }

    fun `lowest block has no speed factor for feet below it`() {
        val session = bottom(false)
        session[0, BOTTOM, 0] = session.state("soul_sand")
        assertEquals(session.spawn(y = BOTTOM + 1.0).physics().positionInfo.velocityState, session.state("soul_sand"))
        assertNull(session.spawn(y = BOTTOM - 0.3).physics().positionInfo.velocityState)
    }

    private data class Row(val height: Double, val swimming: Boolean, val y: Double, val velocity: Double)

    companion object {
        private const val BOTTOM = -64
    }
}
