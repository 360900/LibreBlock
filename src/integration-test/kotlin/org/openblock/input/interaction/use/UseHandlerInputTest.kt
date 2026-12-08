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

package org.openblock.input.interaction.use

import org.openblock.data.container.equipment.EquipmentSlots
import org.openblock.data.container.stack.ItemStack
import org.openblock.data.physics.PhysicsTestUtil
import org.openblock.data.registries.item.items.weapon.defend.ShieldItem
import org.openblock.data.registries.items.EggTest0
import org.openblock.input.interaction.InteractionTestUtil.tick
import org.openblock.input.interaction.InteractionTestUtil.unsafePress
import org.openblock.input.interaction.InteractionTestUtil.unsafeRelease
import org.openblock.protocol.network.session.play.PacketTestUtil.assertNoPacket
import org.openblock.protocol.network.session.play.PacketTestUtil.assertPacket
import org.openblock.protocol.network.session.play.SessionTestUtil
import org.openblock.protocol.packets.c2s.play.entity.move.PositionRotationC2SP
import org.openblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP
import org.openblock.protocol.packets.c2s.play.entity.player.SwingArmC2SP
import org.openblock.protocol.packets.c2s.play.item.UseItemC2SP
import org.testng.annotations.Test

@Test(groups = ["interaction"], dependsOnGroups = ["item"])
class UseHandlerInputTest {

    fun singlePress() {
        val session = SessionTestUtil.createSession(1)
        val player = PhysicsTestUtil.createPlayer(session)
        val handler = UseHandler(session.camera.interactions)
        player.items.inventory[EquipmentSlots.MAIN_HAND] = ItemStack(EggTest0.item, 16)

        handler.unsafePress()
        session.assertPacket(PositionRotationC2SP::class.java)
        session.assertPacket(UseItemC2SP::class.java)
        session.assertPacket(SwingArmC2SP::class.java)
        handler.unsafeRelease()
        session.assertNoPacket()
    }

    fun continuesPress() {
        val session = SessionTestUtil.createSession(1)
        val player = PhysicsTestUtil.createPlayer(session)
        val handler = UseHandler(session.camera.interactions)
        player.items.inventory[EquipmentSlots.MAIN_HAND] = ItemStack(EggTest0.item, 16)

        handler.unsafePress()
        session.assertPacket(PositionRotationC2SP::class.java)
        session.assertPacket(UseItemC2SP::class.java)
        session.assertPacket(SwingArmC2SP::class.java)
        session.assertNoPacket()

        handler.tick(); session.assertNoPacket()
        handler.tick(); session.assertNoPacket()
        handler.tick(); session.assertNoPacket()

        handler.tick()

        session.assertPacket(PositionRotationC2SP::class.java)
        session.assertPacket(UseItemC2SP::class.java)
        session.assertPacket(SwingArmC2SP::class.java)

        handler.unsafeRelease()
        session.assertNoPacket()
    }

    fun longUse() {
        val session = SessionTestUtil.createSession(1)
        val player = PhysicsTestUtil.createPlayer(session)
        val handler = UseHandler(session.camera.interactions)
        player.items.inventory[EquipmentSlots.MAIN_HAND] = ItemStack(ShieldItem())

        handler.unsafePress()
        session.assertPacket(PositionRotationC2SP::class.java)
        session.assertPacket(UseItemC2SP::class.java)

        handler.tick(); session.assertNoPacket()

        handler.unsafeRelease()
        session.assertPacket(PlayerActionC2SP::class.java)
    }
}
