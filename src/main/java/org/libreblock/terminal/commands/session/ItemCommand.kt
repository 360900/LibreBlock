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

package org.libreblock.terminal.commands.session

import org.libreblock.commands.nodes.ArgumentNode
import org.libreblock.commands.nodes.LiteralNode
import org.libreblock.commands.parser.minecraft.resource.ResourceParser
import org.libreblock.commands.stack.CommandStack
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.stack.StackableItem
import org.libreblock.protocol.packets.c2s.play.item.ItemStackCreateC2SP
import org.libreblock.terminal.commands.CommandException

object ItemCommand : SessionCommand {
    override var node = LiteralNode("item")
        .addChild(LiteralNode("create").addChild(ArgumentNode("type", ResourceParser(minecraft("item")), executor = { it.create() })))


    private fun CommandStack.create() {
        val session = joined
        val name = this.get<ResourceLocation>("type")!!
        val type = session.registries.item[name] ?: throw CommandException("Item type not found: $name")

        if (session.player.gamemode != Gamemodes.CREATIVE) throw CommandException("Not in creative mode!")

        val stack = ItemStack(type, count = if (type is StackableItem) type.maxStackSize else 1)

        val inventory = session.player.items.inventory
        val before = inventory.slots.map { it.stack }
        inventory.add(stack)
        for ((slotId, slot) in inventory.slots.withIndex()) {
            if (slot.stack != before[slotId]) session.connection.send(ItemStackCreateC2SP(slotId, slot.stack))
        }
    }
}
