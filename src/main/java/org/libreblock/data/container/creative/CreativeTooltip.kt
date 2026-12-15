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

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.ItemTooltipGenerator
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.protocol.network.session.play.PlaySession

/** Search tooltip lines and the creative extras (ui/creative-inventory rules 32 and 38). */
object CreativeTooltip {
    fun translate(session: PlaySession, key: String, vararg arguments: Any?): ChatComponent {
        val data = if (arguments.isEmpty()) mapOf("translate" to key) else mapOf("translate" to key, "with" to arguments.toList())
        return ChatComponent.of(data, translator = session.language)
    }

    /** Rule 32: no player, but the level supplies the duration rate (data/potion-effects 14). */
    private fun context(session: PlaySession) = ItemTooltipGenerator.TooltipContext(
        session.language, session.registries, session.tags, creative = true, hasPlayer = false,
        tickRate = session.world.ticks.rate,
    )

    fun name(stack: ItemStack, session: PlaySession) = ItemTooltipGenerator.hoverName(stack, context(session))

    fun base(stack: ItemStack, session: PlaySession) = ItemTooltipGenerator.generate(stack, context(session))

    /**
     * Rule 38: blue tab titles after the name, then dark purple visible tags, when the base is non-empty and the slot
     * is not a grid cell of a selected category tab.
     */
    fun extend(base: List<ChatComponent>, stack: ItemStack, selected: CreativeTabs, gridCell: Boolean, contents: CreativeContents, search: CreativeSearch, session: PlaySession) =
        extend(base, stack, selected, gridCell, contents, search.visible, session)

    internal fun extend(base: List<ChatComponent>, stack: ItemStack, selected: CreativeTabs, gridCell: Boolean, contents: CreativeContents, visible: Map<ResourceLocation, List<RegistryItem>>, session: PlaySession): List<ChatComponent> {
        if (base.isEmpty() || (selected.type == CreativeTabs.Types.CATEGORY && gridCell)) return base
        val lines = base.toMutableList()
        if (selected == CreativeTabs.SEARCH && gridCell) {
            for ((tag, items) in visible) {
                if (stack.item !in items) continue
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
