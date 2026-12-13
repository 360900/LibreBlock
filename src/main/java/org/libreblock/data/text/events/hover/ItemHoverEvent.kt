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

package org.libreblock.data.text.events.hover

import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.block.BlockEntityNbt
import org.libreblock.protocol.network.session.play.PlaySession

/** A show_item hover event: the item template of protocol/item-components, made into a stack when shown (ui/chat statement 30). */
class ItemHoverEvent(val template: Map<String, Any?>) : HoverEvent {

    override fun serialize(json: Boolean): JsonObject = mutableMapOf<String, Any>("action" to name).apply { for ((key, value) in template) if (value != null) this[key] = value }

    fun stack(session: PlaySession): ItemStack? = try {
        BlockEntityNbt.itemStack(session, template)
    } catch (_: Throwable) {
        null
    }

    companion object : HoverEventFactory<ItemHoverEvent> {
        override val name: String = "show_item"

        override fun build(json: JsonObject, restricted: Boolean): ItemHoverEvent {
            val data = json["contents"] ?: json["value"]
            return ItemHoverEvent(if (data is Map<*, *>) data.mapKeys { it.key.toString() } else json.filterKeys { it != "action" })
        }
    }
}
