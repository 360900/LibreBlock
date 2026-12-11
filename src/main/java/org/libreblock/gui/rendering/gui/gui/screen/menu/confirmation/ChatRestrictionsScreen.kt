/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation

import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ChatModes

/** Lists the current chat restrictions; opened from the chat's restricted prompt (spec ui/chat statement 33). */
class ChatRestrictionsScreen(guiRenderer: GUIRenderer, mode: ChatModes) : Menu(guiRenderer, 300.0f) {

    init {
        val language = guiRenderer.context.session?.language
        val restriction = if (mode == ChatModes.NOTHING) "chat_restriction.chat_and_commands_disabled_by_options" else "chat_restriction.chat_disabled_by_options"
        add(TextElement(guiRenderer, language?.forceTranslate(minecraft(restriction)) ?: restriction, background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER)))
        add(ButtonElement(guiRenderer, language?.forceTranslate(minecraft("gui.back")) ?: "gui.back".i18n()) { guiRenderer.gui.pop() })
    }
}
