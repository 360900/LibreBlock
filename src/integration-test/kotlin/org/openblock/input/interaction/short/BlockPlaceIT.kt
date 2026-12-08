/*
 * OpenBlock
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

package org.openblock.input.interaction.short

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.openblock.camera.target.targets.BlockTarget
import org.openblock.data.container.equipment.EquipmentSlots
import org.openblock.data.container.stack.ItemStack
import org.openblock.data.direction.Directions
import org.openblock.data.entities.entities.player.Hands
import org.openblock.data.registries.item.items.fire.FireChargeItem
import org.openblock.data.world.positions.BlockPosition
import org.openblock.input.interaction.InteractionTestUtil
import org.openblock.input.interaction.InteractionTestUtil.assertUseItem
import org.openblock.input.interaction.InteractionTestUtil.unsafePress
import org.openblock.input.interaction.InteractionTestUtil.unsafeRelease
import org.openblock.protocol.network.session.play.PacketTestUtil.assertNoPacket
import org.openblock.protocol.network.session.play.PacketTestUtil.assertPacket
import org.openblock.protocol.packets.c2s.play.block.BlockInteractC2SP
import org.openblock.protocol.packets.c2s.play.entity.move.PositionRotationC2SP
import org.openblock.protocol.packets.c2s.play.entity.player.SwingArmC2SP
import org.openblock.test.IT
import org.testng.SkipException
import org.testng.annotations.Test

@Test(groups = ["interaction"], dependsOnGroups = ["item", "block"])
class BlockPlaceIT {

    fun fireChargePlace() { // bedwars
        val session = InteractionTestUtil.createSession()
        val item = session.registries.item[FireChargeItem] ?: throw SkipException("fire charge")
        session.camera.target::target.forceSet(DataObserver(BlockTarget(Vec3d.EMPTY, 1.0, Directions.UP, IT.BLOCK_1, null, BlockPosition.EMPTY)))
        session.player.items.inventory[EquipmentSlots.MAIN_HAND] = ItemStack(item, 2)
        val use = session.camera.interactions.use

        use.unsafePress()
        use.unsafeRelease()

        session.assertPacket(BlockInteractC2SP(BlockPosition.EMPTY, Directions.UP, Vec3d.EMPTY, ItemStack(item, 2), Hands.MAIN, false, 1))
        session.assertPacket(SwingArmC2SP(Hands.MAIN))
        // TODO: check placed fire?
        session.assertNoPacket()

        session.camera.target::target.forceSet(DataObserver(null))

        use.unsafePress()
        use.unsafeRelease()

        session.assertPacket(PositionRotationC2SP::class.java)
        session.assertUseItem(Hands.MAIN)
        session.assertNoPacket()
    }
}
