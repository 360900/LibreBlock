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

package org.libreblock.gui.rendering.gui.hud.elements.wawla

import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.ChatComponentUtil.removeTrailingNewlines
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.KUtil.format

/** One text of the box; two rows that are equal look the same */
data class WawlaRow(val text: ChatComponent, val scale: Float = 1.0f) {

    companion object {
        const val NAME_SCALE = 1.25f
        const val IDENTIFIER_SCALE = 1.2f

        fun name(session: PlaySession, name: ChatComponent?, translationKey: ResourceLocation?, item: Identified): WawlaRow {
            val text = name ?: session.language.translate(translationKey) ?: ChatComponent.of(item.identifier)
            text.setFallbackColor(ChatColors.WHITE)
            return WawlaRow(text, NAME_SCALE)
        }

        /** [text] in gray without its trailing line breaks; null when nothing is left */
        fun information(text: ChatComponent): WawlaRow? {
            if (text is BaseComponent) text.removeTrailingNewlines()
            if (text.length == 0) return null
            text.setFallbackColor(ChatColors.GRAY)
            return WawlaRow(text)
        }

        fun identifier(item: Identified) = WawlaRow(ChatComponent.of(item.identifier.format()), IDENTIFIER_SCALE)

        /** The namespace, unless it is the game's own */
        fun mod(item: Identified): WawlaRow? {
            val namespace = item.identifier.namespace
            if (namespace == Namespaces.DEFAULT) return null
            return WawlaRow(TextComponent(namespace).color(ChatColors.BLUE))
        }
    }
}
