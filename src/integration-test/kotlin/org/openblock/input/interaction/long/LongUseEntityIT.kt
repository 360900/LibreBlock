/*
 * OpenBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.openblock.input.interaction.long

import org.openblock.data.container.equipment.EquipmentSlots
import org.openblock.data.container.stack.ItemStack
import org.openblock.data.entities.entities.player.Hands
import org.openblock.data.registries.item.items.weapon.defend.ShieldItem
import org.openblock.input.interaction.InteractionTestUtil
import org.openblock.input.interaction.InteractionTestUtil.assertUseItem
import org.openblock.input.interaction.InteractionTestUtil.lookAtPig
import org.openblock.input.interaction.InteractionTestUtil.tick
import org.openblock.input.interaction.InteractionTestUtil.unsafePress
import org.openblock.protocol.network.session.play.PacketTestUtil.assertNoPacket
import org.openblock.protocol.network.session.play.PacketTestUtil.assertPacket
import org.openblock.protocol.packets.c2s.play.entity.interact.EntityEmptyInteractC2SP
import org.openblock.protocol.packets.c2s.play.entity.interact.EntityInteractPositionC2SP
import org.openblock.protocol.packets.c2s.play.entity.move.PositionRotationC2SP
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["interaction"], dependsOnGroups = ["item", "block"])
class LongUseEntityIT {


    fun shieldOnPig() {
        val session = InteractionTestUtil.createSession()
        session.player.items.inventory[EquipmentSlots.MAIN_HAND] = ItemStack(ShieldItem())
        session.lookAtPig()
        val use = session.camera.interactions.use


        use.unsafePress()
        use.tick(10)
        session.assertPacket(EntityInteractPositionC2SP::class.java).let { assertEquals(it.hand, Hands.MAIN) }
        session.assertPacket(EntityEmptyInteractC2SP::class.java).let { assertEquals(it.hand, Hands.MAIN) }

        session.assertPacket(PositionRotationC2SP::class.java)
        session.assertUseItem(Hands.MAIN)

        session.assertNoPacket()
    }

    fun shieldOffhandOnPig() {
        val session = InteractionTestUtil.createSession()
        session.player.items.inventory[EquipmentSlots.OFF_HAND] = ItemStack(ShieldItem())
        session.lookAtPig()
        val use = session.camera.interactions.use


        use.unsafePress()
        use.tick(10)

        session.assertPacket(EntityInteractPositionC2SP::class.java).let { assertEquals(it.hand, Hands.MAIN) }
        session.assertPacket(EntityEmptyInteractC2SP::class.java).let { assertEquals(it.hand, Hands.MAIN) }
        session.assertPacket(EntityInteractPositionC2SP::class.java).let { assertEquals(it.hand, Hands.OFF) }
        session.assertPacket(EntityEmptyInteractC2SP::class.java).let { assertEquals(it.hand, Hands.OFF) }

        session.assertPacket(PositionRotationC2SP::class.java)
        session.assertUseItem(Hands.OFF)

        session.assertNoPacket()
    }

    fun carrotsOnPigWithHunger() {
        val session = InteractionTestUtil.createSession()
        session.player.items.inventory[EquipmentSlots.MAIN_HAND] = ItemStack(ShieldItem())
        session.lookAtPig()
        val use = session.camera.interactions.use


        use.unsafePress()
        use.tick(10)
        // TODO: use entity at (h=0)
        // TODO: use entity (h=0)

        // TODO: arm animation (after animation status packet)

        // TODO: continuing of use entity packets
    }

    fun goldenAppleOnPig() {
        val session = InteractionTestUtil.createSession()
        session.player.items.inventory[EquipmentSlots.MAIN_HAND] = ItemStack(ShieldItem())
        session.lookAtPig()
        val use = session.camera.interactions.use


        use.unsafePress()
        use.tick(10)
        // TODO: use entity at (h=0)
        // TODO: use entity (h=0)
        // position look
        // use item
        // wait
        // use entity at
        // use entity
        // position look
        // use item
        // block dig (stopping)
    }
}
