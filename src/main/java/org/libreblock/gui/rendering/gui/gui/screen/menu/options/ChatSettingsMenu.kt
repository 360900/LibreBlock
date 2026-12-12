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

package org.libreblock.gui.rendering.gui.gui.screen.menu.options

import org.libreblock.config.options.GameOption
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsListScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText

/**
 * Chat Settings (spec ui/screens statement 45): the rows of every option whose feature LibreBlock has, bound to `options.txt`; LibreBlock's Hide Chat toggle sits at the end.
 * Command Suggestions is left out until the chat suggests commands.
 */
class ChatSettingsMenu(guiRenderer: GUIRenderer) : OptionsListScreen(guiRenderer, ScreenText.tr(guiRenderer.context, "options.chat.title")) {
    private val chat = guiRenderer.context.environment.profiles.gui.chat

    init {
        small(
            cycleOption("options.chat.visibility", options.chatVisibility, listOf(0, 1, 2)) { tr("options.chat.visibility.${VISIBILITY[it]}").message },
            toggleOption("options.chat.color", options.chatColors),
            toggleOption("options.chat.links", options.chatLinks),
            toggleOption("options.chat.links.prompt", options.chatLinksPrompt),
            chatOpacityOption(),
            textBackgroundOpacityOption(),
            unitOption("options.chat.scale", options.chatScale),
            lineSpacingOption(),
            chatDelayOption(),
            pixels("options.chat.width", options.chatWidth, OptionsSpec::chatWidth),
            pixels("options.chat.height.focused", options.chatHeightFocused, OptionsSpec::chatHeight),
            pixels("options.chat.height.unfocused", options.chatHeightUnfocused, OptionsSpec::chatHeight),
            narratorOption(),
            toggleOption("options.hideMatchedNames", options.hideMatchedNames),
            toggleOption("options.reducedDebugInfo", options.reducedDebugInfo),
            toggleOption("options.onlyShowSecureChat", options.onlyShowSecureChat),
            toggleOption("options.chat.drafts", options.saveChatDrafts),
            toggle(tr("menu.options.chat.hidden").message, { chat.hidden }) { chat.hidden = it },
        )
    }

    private fun pixels(key: String, option: GameOption<Double>, pixels: (Double) -> Int) = unitOption(key, option) { caption, value -> OptionsSpec.pixels(caption, pixels(value)) }

    companion object : GUIBuilder<LayoutedGUIElement<ChatSettingsMenu>> {
        private val VISIBILITY = listOf("full", "system", "hidden")

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<ChatSettingsMenu> {
            return LayoutedGUIElement(ChatSettingsMenu(guiRenderer))
        }
    }
}
