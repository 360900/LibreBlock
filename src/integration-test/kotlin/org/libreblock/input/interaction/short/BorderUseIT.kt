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

package org.libreblock.input.interaction.short

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.interaction.InteractionTestUtil
import org.libreblock.input.interaction.InteractionTestUtil.lookAtPig
import org.libreblock.input.interaction.InteractionTestUtil.unsafePress
import org.libreblock.input.interaction.InteractionTestUtil.unsafeRelease
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertNoPacket
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertPacket
import org.libreblock.protocol.packets.c2s.play.block.BlockInteractC2SP
import org.libreblock.protocol.packets.c2s.play.entity.interact.EntityInteractPositionC2SP
import org.libreblock.test.IT
import org.testng.annotations.Test

@Test(groups = ["interaction"], dependsOnGroups = ["item", "block"])
class BorderUseIT {

    private fun use(block: BlockPosition, direction: Directions) = InteractionTestUtil.createSession().apply {
        world.border.setSize(20.0)
        camera.target::target.forceSet(DataObserver(BlockTarget(Vec3d(10.0, 0.5, 0.5), 1.0, direction, IT.BLOCK_1, null, block)))
        camera.interactions.use.unsafePress()
    }

    fun useOnFaceOnMaxEdgeOfBlockInside() {
        val session = use(BlockPosition(9, 0, 0), Directions.EAST)
        session.assertPacket(BlockInteractC2SP(BlockPosition(9, 0, 0), Directions.EAST, Vec3d(1.0, 0.5, 0.5), null, Hands.MAIN, false))
    }

    fun useOnBlockOutsideFails() {
        val session = use(BlockPosition(10, 0, 0), Directions.WEST)
        session.assertNoPacket()
    }

    fun useOnEntityOutsideDoesNothing() {
        val session = InteractionTestUtil.createSession()
        session.world.border.setSize(20.0)
        val pig = session.lookAtPig()
        pig.init()
        pig.forceTeleport(Vec3d(10.5, 0.0, 0.0))
        session.camera.interactions.use.unsafePress()
        session.assertNoPacket()
        session.camera.interactions.use.unsafeRelease()

        pig.forceTeleport(Vec3d(9.5, 0.0, 0.0))
        session.camera.interactions.use.unsafePress()
        session.assertPacket(EntityInteractPositionC2SP::class.java)
    }
}
