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

package org.libreblock.data.registries.item.items.book

import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.factory.ItemFactory
import org.libreblock.data.registries.item.handler.item.ItemUseHandler
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.registries.Registries
import org.libreblock.input.interaction.InteractionResults
import org.libreblock.modding.event.events.OpenBookEvent

/** Opens the writable book editor locally when the stack carries its content (spec ui/book-sign-edit, statement 7). */
class WritableBookItem(identifier: ResourceLocation = this.identifier) : Item(identifier), ItemUseHandler {

    override fun useItem(player: LocalPlayerEntity, hand: Hands, stack: ItemStack): InteractionResults {
        if (CONTENT !in stack.components.removed) player.session.events.fire(OpenBookEvent(player.session, hand, true))
        return InteractionResults.SUCCESS
    }

    companion object : ItemFactory<WritableBookItem> {
        override val identifier = minecraft("writable_book")
        val CONTENT = minecraft("writable_book_content")
        val WRITTEN_CONTENT = minecraft("written_book_content")

        override fun build(registries: Registries, data: JsonObject) = WritableBookItem()
    }
}
