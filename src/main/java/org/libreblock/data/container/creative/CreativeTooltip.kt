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

package org.libreblock.data.container.creative

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.primitive.IntUtil.toInt
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.tags.MinecraftTagTypes

/** Item tooltip lines as far as the client builds them, and the creative extras (ui/creative-inventory rules 32 and 38). */
object CreativeTooltip {
    private val ENCHANTMENT = minecraft("enchantment")
    private val ENCHANTMENTS = minecraft("enchantments")
    private val STORED_ENCHANTMENTS = minecraft("stored_enchantments")
    private val CUSTOM_NAME = minecraft("custom_name")
    private val ITEM_NAME = minecraft("item_name")
    private val LORE = minecraft("lore")

    fun translate(session: PlaySession, key: String, vararg arguments: Any?): ChatComponent {
        val data = if (arguments.isEmpty()) mapOf("translate" to key) else mapOf("translate" to key, "with" to arguments.toList())
        return ChatComponent.of(data, translator = session.language)
    }

    fun name(stack: ItemStack, session: PlaySession): ChatComponent {
        stack.components[CUSTOM_NAME]?.let { return ChatComponent.ofTree(it, session.language, null, false) }
        stack.components[ITEM_NAME]?.let { return ChatComponent.ofTree(it, session.language, null, false) }
        return stack.getDisplayName(session.language)
    }

    /** The base lines: hover name, enchantments and lore. */
    fun base(stack: ItemStack, session: PlaySession): List<ChatComponent> {
        val lines = mutableListOf(name(stack, session))
        val enchantments = session.registries.synced[ENCHANTMENT]
        for (type in listOf(STORED_ENCHANTMENTS, ENCHANTMENTS)) {
            val levels = stack.components[type]?.unsafeCast<Map<Int, Int>>() ?: continue
            for ((id, level) in levels) {
                val (name, element) = enchantments?.getOrNull(id) ?: continue
                val description = element?.get("description")?.let { ChatComponent.ofTree(it, session.language, null, false) } ?: translate(session, "enchantment.${name.namespace}.${name.path}")
                val max = element?.get("max_level")?.toInt() ?: 1
                val text = if (level != 1 || max != 1) "${description.message} ${translate(session, "enchantment.level.$level").message}" else description.message
                lines += TextComponent(text, color = ChatColors.GRAY)
            }
        }
        stack.components[LORE]?.unsafeCast<List<Any?>>()?.let { lore -> lines += lore.map { ChatComponent.ofTree(it, session.language, null, false) } }
        return lines
    }

    /**
     * Rule 38: blue tab titles after the name, then dark purple visible tags, when the base is non-empty and the slot
     * is not a grid cell of a selected category tab.
     */
    fun extend(base: List<ChatComponent>, stack: ItemStack, selected: CreativeTabs, gridCell: Boolean, contents: CreativeContents, search: CreativeSearch, session: PlaySession): List<ChatComponent> {
        if (base.isEmpty() || (selected.type == CreativeTabs.Types.CATEGORY && gridCell)) return base
        val lines = base.toMutableList()
        if (selected == CreativeTabs.SEARCH && gridCell) {
            val tags = session.tags[MinecraftTagTypes.ITEM]
            for (tag in search.visibleTags) {
                if (tags?.isIn(tag, stack.item) != true) continue
                lines.add(1, TextComponent("#$tag", color = ChatColors.DARK_PURPLE))
            }
        }
        var index = 1
        for (tab in contents.shown) {
            if (tab == CreativeTabs.SEARCH || stack !in contents[tab]) continue
            lines.add(index++, translate(session, tab.translationKey).apply { setFallbackColor(ChatColors.BLUE) })
        }
        return lines
    }
}
