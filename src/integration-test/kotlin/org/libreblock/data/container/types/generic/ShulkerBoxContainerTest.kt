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

package org.libreblock.data.container.types.generic

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.container.TestItem1
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.player.local.PlayerItemManager
import org.libreblock.data.registries.blocks.types.entity.storage.ShulkerBoxBlock
import org.libreblock.data.registries.containers.ContainerType
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.test.IT
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["container"])
class ShulkerBoxContainerTest {

    private fun create(): ShulkerBoxContainer {
        val session = PlaySession::class.java.allocate()
        val player = LocalPlayerEntity::class.java.allocate()
        player::session.forceSet(session)
        player::items.forceSet(PlayerItemManager(player))
        session::player.forceSet(player)

        val container = ShulkerBoxContainer(session, ContainerType(ShulkerBoxContainer.identifier, ShulkerBoxContainer), null, 1)

        return container
    }

    fun `can put any item in slot`() {
        val slot = ShulkerBoxContainer.ShulkerBoxSlotType
        val stack = ItemStack(TestItem1)

        assertTrue(slot.canPut(create(), 1, stack))
    }

    fun `can not put shulker boxes into slot`() {
        val slot = ShulkerBoxContainer.ShulkerBoxSlotType
        val stack = ItemStack(IT.REGISTRIES.item[ShulkerBoxBlock.identifier]!!)

        assertFalse(slot.canPut(create(), 1, stack))
    }

    fun `can not put white shulker boxes into slot`() {
        val slot = ShulkerBoxContainer.ShulkerBoxSlotType
        val stack = ItemStack(IT.REGISTRIES.item[ShulkerBoxBlock.White.identifier]!!)

        assertFalse(slot.canPut(create(), 1, stack))
    }
}
