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

package org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer

import org.libreblock.client.server.ServerCard
import org.libreblock.client.server.ServerConnector
import org.libreblock.config.profile.profiles.eros.server.entries.LANServer
import org.libreblock.config.key.KeyCodes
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
import org.libreblock.gui.rendering.gui.gui.screen.title.account.AccountsScreen
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.util.DNSUtil

class DirectConnectScreen(guiRenderer: GUIRenderer) : Menu(guiRenderer, PREFERRED_WIDTH) {
    private val account = guiRenderer.environment.profiles.account
    val address = TextBoxElement(guiRenderer, "", IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("addServer.enterIp")).message, onChangeCallback = ::updateJoin)
    private val join = ButtonElement(guiRenderer, "selectServer.select".i18n(), true) { submit() }
    private val cancel = ButtonElement(guiRenderer, "gui.cancel".i18n()) { guiRenderer.gui.pop() }

    var connect: (String) -> Unit = { ServerConnector.connect(guiRenderer, ServerCard(LANServer(it))) }

    init {
        this += TextElement(guiRenderer, "multiplayer.direct.title".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 2.0f))
        this += address
        add(join, cancel)
    }

    override fun onOpen() {
        super.onOpen()
        address.value = ""
        updateJoin()
        focus(address)
    }

    override fun tick() {
        super.tick()
        updateJoin()
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (key == KeyCodes.KEY_ENTER && type != KeyChangeTypes.RELEASE && focusedElement === address) {
            submit()
            return true
        }
        return super.onKey(key, type)
    }

    private fun updateJoin() {
        join.disabled = address.value.isBlank()
    }

    private fun submit() {
        if (address.value.isBlank()) return
        if (account.selected == null) {
            AccountsScreen.open(guiRenderer)
            return
        }
        val value = DNSUtil.fixAddress(address.value.trim().replace(ProtocolDefinition.TEXT_COMPONENT_FORMATTING_PREFIX.toString(), ""))
        if (value.isBlank()) return
        connect(value)
    }

    companion object : GUIBuilder<LayoutedGUIElement<DirectConnectScreen>> {
        private const val PREFERRED_WIDTH = 300.0f

        fun open(guiRenderer: GUIRenderer) = guiRenderer.gui.push(this)

        override fun build(guiRenderer: GUIRenderer) = LayoutedGUIElement(DirectConnectScreen(guiRenderer))
    }
}
