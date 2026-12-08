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

package org.libreblock.input.interaction.short

import org.libreblock.data.container.TestItem3
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.input.interaction.InteractionTestUtil
import org.libreblock.input.interaction.InteractionTestUtil.unsafePress
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertOnlyPacket
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertPacket
import org.libreblock.protocol.packets.c2s.play.entity.move.PositionRotationC2SP
import org.libreblock.protocol.packets.c2s.play.item.UseItemC2SP
import org.testng.annotations.Test

@Test(groups = ["interaction"], dependsOnGroups = ["item", "block"])
class OnAirUseIT {

    fun coalOnAir() {
        val session = InteractionTestUtil.createSession()
        session.player.items.inventory[EquipmentSlots.MAIN_HAND] = ItemStack(TestItem3)
        val use = session.camera.interactions.use

        use.unsafePress()

        session.assertPacket(PositionRotationC2SP::class.java)
        session.assertOnlyPacket(UseItemC2SP(Hands.MAIN))
    }

    fun coalOnAir2() {
        val session = InteractionTestUtil.createSession()
        session.player.items.inventory[EquipmentSlots.OFF_HAND] = ItemStack(TestItem3)
        val use = session.camera.interactions.use

        use.unsafePress()

        session.assertPacket(PositionRotationC2SP::class.java)
        session.assertOnlyPacket(UseItemC2SP(Hands.OFF))
    }

    fun testCoalOnAir3() {
        val session = InteractionTestUtil.createSession()
        session.player.items.inventory[EquipmentSlots.MAIN_HAND] = ItemStack(TestItem3)
        session.player.items.inventory[EquipmentSlots.OFF_HAND] = ItemStack(TestItem3)
        val use = session.camera.interactions.use

        use.unsafePress()

        session.assertPacket(PositionRotationC2SP::class.java)
        session.assertPacket(UseItemC2SP(Hands.MAIN, 1))
        session.assertPacket(PositionRotationC2SP::class.java)
        session.assertOnlyPacket(UseItemC2SP(Hands.OFF, 2))
    }
}
