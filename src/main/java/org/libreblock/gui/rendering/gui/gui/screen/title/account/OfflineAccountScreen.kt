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

package org.libreblock.gui.rendering.gui.gui.screen.title.account

import org.libreblock.client.account.AccountService
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.profiles.account.AccountProfile
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.protocol.ProtocolDefinition

class OfflineAccountScreen(guiRenderer: GUIRenderer) : Menu(guiRenderer, PREFERRED_WIDTH) {
    private val profile: AccountProfile = guiRenderer.context.environment.profiles.account
    private val username = TextBoxElement(guiRenderer, "", IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("main.account.add.offline.username.placeholder")).message, maxLength = 16, onChangeCallback = { updateAdd() })
    private val add = ButtonElement(guiRenderer, "main.account.add.offline.add_button".i18n(), true) { add() }
    private val cancel = ButtonElement(guiRenderer, ScreenText.tr(context, "gui.cancel")) { guiRenderer.gui.pop() }

    init {
        this += TextElement(guiRenderer, "main.account.add.offline.title".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 2.0f))
        this += TextElement(guiRenderer, "main.account.add.offline.description".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
        this += TextElement(guiRenderer, "main.account.add.offline.username.label".i18n(), background = null)
        username.narrationName = { IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("main.account.add.offline.username.label")).message }
        this += username
        add(cancel, add)
    }

    override val initialFocus get() = username

    override fun onOpen() {
        super.onOpen()
        username.value = ""
        updateAdd()
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (key == KeyCodes.KEY_ENTER && type != KeyChangeTypes.RELEASE && focusedElement === username) {
            add()
            return true
        }
        return super.onKey(key, type)
    }

    private fun updateAdd() {
        val value = username.value
        add.disabled = !ProtocolDefinition.MINECRAFT_NAME_VALIDATOR.matcher(value).matches() || profile.entries.containsKey(value)
    }

    private fun add() {
        if (add.disabled) return
        AccountService.addOffline(profile, username.value)
        guiRenderer.gui.pop()
    }

    companion object : GUIBuilder<LayoutedGUIElement<OfflineAccountScreen>> {
        private const val PREFERRED_WIDTH = 260.0f

        fun open(guiRenderer: GUIRenderer) {
            guiRenderer.gui.push(this)
        }

        override fun build(guiRenderer: GUIRenderer) = LayoutedGUIElement(OfflineAccountScreen(guiRenderer))
    }
}
