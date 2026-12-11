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

package org.libreblock.input.interaction

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.interaction.InteractionManager.Keys
import org.libreblock.input.interaction.InteractionSpecUtil.clientTick
import org.libreblock.input.interaction.InteractionSpecUtil.create
import org.libreblock.input.interaction.InteractionSpecUtil.entity
import org.libreblock.input.interaction.InteractionSpecUtil.packets
import org.libreblock.input.interaction.InteractionSpecUtil.press
import org.libreblock.input.interaction.InteractionSpecUtil.stone
import org.libreblock.protocol.packets.c2s.play.block.BlockInteractC2SP
import org.libreblock.protocol.packets.c2s.play.entity.interact.EntityInteractPositionC2SP
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["interaction"], dependsOnGroups = ["item", "block"])
class BorderUseIT {

    private fun use(block: BlockPosition, direction: Directions) = create().apply {
        session.world.border.setSize(20.0)
        session.camera.target::result.forceSet(BlockTarget(Vec3d(10.0, 0.5, 0.5), 1.0, direction, stone(session), null, block))
        session.camera.interactions.use.start()
    }

    fun useOnFaceOnMaxEdgeOfBlockInside() {
        val player = use(BlockPosition(9, 0, 0), Directions.EAST)
        val packets = player.session.packets()
        assertEquals(packets.first(), BlockInteractC2SP(BlockPosition(9, 0, 0), Directions.EAST, Vec3d(1.0, 0.5, 0.5), null, Hands.MAIN, false, 1))
    }

    fun useOnBlockOutsideFails() {
        val player = use(BlockPosition(10, 0, 0), Directions.WEST)
        assertTrue(player.session.packets().isEmpty())
    }

    fun useOnEntityOutsideDoesNothing() {
        val player = create(yaw = -90.0f, floor = true)
        val session = player.session
        session.world.border.setSize(20.0)
        player.forceTeleport(Vec3d(8.0, 64.0, 0.0))

        val outside = session.entity(AABB(10.0, 65.0, -0.5, 11.0, 66.0, 0.5), Vec3d(10.5, 65.0, 0.0), id = 11)
        player.press(Keys.USE)
        assertTrue(player.clientTick().isEmpty())
        session.camera.interactions.useDown = false
        session.world.entities.remove(outside)

        session.entity(AABB(9.0, 65.0, -0.5, 10.0, 66.0, 0.5), Vec3d(9.5, 65.0, 0.0), id = 12)
        repeat(4) { player.clientTick() }
        player.press(Keys.USE)
        val packets = player.clientTick()
        assertTrue(packets.isNotEmpty() && packets.all { it is EntityInteractPositionC2SP })
    }
}
