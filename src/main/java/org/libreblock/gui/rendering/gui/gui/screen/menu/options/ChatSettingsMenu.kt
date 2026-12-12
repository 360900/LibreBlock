/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.menu.options

import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.buttons.BooleanDelegateButton
import org.libreblock.gui.rendering.gui.gui.screen.menu.buttons.EnumDelegateButton
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsListScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText

/** Chat Settings (spec ui/screens statement 45) with the options LibreBlock has. */
class ChatSettingsMenu(guiRenderer: GUIRenderer) : OptionsListScreen(guiRenderer, ScreenText.tr(guiRenderer.context, "options.chat.title")) {
    private val chat = guiRenderer.context.environment.profiles.gui.chat
    private val hud = guiRenderer.context.environment.profiles.gui.hud

    init {
        small(
            EnumDelegateButton(guiRenderer, "menu.options.chat.mode".i18n(), delegate = chat::chatMode),
            toggle(tr("options.chat.color").message, { chat.chatColors }) { chat.chatColors = it },
            toggle(tr("options.chat.links").message, { chat.webLinks }) { chat.webLinks = it },
            toggle(tr("options.chat.links.prompt").message, { chat.promptLinks }) { chat.promptLinks = it },
            BooleanDelegateButton(guiRenderer, "menu.options.chat.text_filtering".i18n(), delegate = chat::textFiltering),
            toggle(tr("menu.options.chat.hidden").message, { chat.hidden }) { chat.hidden = it },
            toggle(tr("options.hideMatchedNames").message, { chat.hideMatchedNames }) { chat.hideMatchedNames = it },
            toggle(tr("options.reducedDebugInfo").message, { hud.reducedDebugInfo }) { hud.reducedDebugInfo = it },
        )
    }

    companion object : GUIBuilder<LayoutedGUIElement<ChatSettingsMenu>> {

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<ChatSettingsMenu> {
            return LayoutedGUIElement(ChatSettingsMenu(guiRenderer))
        }
    }
}
