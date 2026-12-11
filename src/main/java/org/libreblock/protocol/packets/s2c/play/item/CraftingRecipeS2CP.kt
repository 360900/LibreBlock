/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.protocol.packets.s2c.play.item

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.readRecipeDisplay
import org.libreblock.recipes.book.GhostRecipe
import org.libreblock.recipes.book.GhostRecipePlacement
import org.libreblock.recipes.book.RecipeBookMenu
import org.libreblock.recipes.book.SlotDisplayResolver
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class CraftingRecipeS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val containerId = buffer.readVarInt()
    val display = buffer.readRecipeDisplay()

    override fun handle(session: PlaySession) {
        val container = session.player.items.opened ?: return
        if (container.id != containerId) return
        val menu = RecipeBookMenu.of(container) ?: return
        val resolver = SlotDisplayResolver(session)
        val slots = LinkedHashMap<Int, List<ItemStack?>>()
        for ((slot, display) in GhostRecipePlacement.cells(this.display, menu.type, menu.width, menu.height, container.items[1] == null)) {
            val stacks = resolver.resolve(display)
            if (stacks.isNotEmpty()) slots[slot] = stacks
        }
        session.player.recipeBook.ghost = GhostRecipe(containerId, if (menu.type.furnace) 2 else 0, slots)
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Crafting recipe (containerId=$containerId, display=$display)" }
    }
}
