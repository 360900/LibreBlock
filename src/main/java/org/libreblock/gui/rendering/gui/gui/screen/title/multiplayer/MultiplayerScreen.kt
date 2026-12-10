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

import org.libreblock.client.server.ConnectError
import org.libreblock.client.server.ServerCard
import org.libreblock.client.server.ServerConnector
import org.libreblock.client.server.ServerFilter
import org.libreblock.client.server.ServerListModel
import org.libreblock.client.server.ServerType
import org.libreblock.client.server.ServerTypes
import org.libreblock.config.profile.profiles.eros.server.entries.ErosServer
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.language.translate.Translated
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.checkbox.SwitchElement
import org.libreblock.gui.rendering.gui.elements.layout.ScrollListElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.title.account.AccountsScreen

class MultiplayerScreen(
    guiRenderer: GUIRenderer,
    private val autoPing: Boolean = true,
) : Menu(guiRenderer, PREFERRED_WIDTH) {
    private val profile = guiRenderer.environment.profiles.eros
    private val account = guiRenderer.environment.profiles.account
    private val model = ServerListModel(profile)
    private val list = ScrollListElement(guiRenderer, ServerEntryElement.ROW_HEIGHT)

    var entries: List<ServerEntryElement> = emptyList()
        private set

    var selected: ServerEntryElement? = null
        private set

    var join: (ServerCard) -> Unit = { ServerConnector.connect(guiRenderer, it) }

    private val title = TextElement(guiRenderer, "multiplayer.title".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 2.0f))
    private val onlineTab = TypeButton(libreblock("multiplayer.tab.online"), ServerTypes.CUSTOM)
    private val lanTab = TypeButton(libreblock("multiplayer.tab.lan"), ServerTypes.LAN)

    private val hideOffline = SwitchElement(guiRenderer, "server_list.hide_offline".i18n(), model.filter.hideOffline, parent = null) {
        profile.server.list.hideOffline = it
        applyFilter()
    }
    private val hideFull = SwitchElement(guiRenderer, "server_list.hide_full".i18n(), model.filter.hideFull, parent = null) {
        profile.server.list.hideFull = it
        applyFilter()
    }
    private val hideEmpty = SwitchElement(guiRenderer, "server_list.hide_empty".i18n(), model.filter.hideEmpty, parent = null) {
        profile.server.list.hideEmpty = it
        applyFilter()
    }

    private val joinButton = ButtonElement(guiRenderer, "selectServer.select".i18n()) { selected?.let(::joinEntry) }
    private val directButton = ButtonElement(guiRenderer, "selectServer.direct".i18n()) { direct() }
    private val addButton = ButtonElement(guiRenderer, "selectServer.add".i18n()) { ServerEditScreen.open(guiRenderer, onSaved = ::rebuild) }
    private val editButton = ButtonElement(guiRenderer, "selectServer.edit".i18n()) { editSelected() }
    private val deleteButton = ButtonElement(guiRenderer, "selectServer.delete".i18n()) { deleteSelected() }
    private val refreshButton = ButtonElement(guiRenderer, "selectServer.refresh".i18n()) { refresh() }
    private val cancelButton = ButtonElement(guiRenderer, "gui.back".i18n()) { guiRenderer.gui.pop() }

    init {
        this += title
        add(onlineTab, lanTab)
        this += list
        add(hideOffline, hideFull, hideEmpty)
        add(joinButton, directButton, addButton)
        add(editButton, deleteButton, refreshButton, cancelButton)
        onlineTab.selected = true
        updateButtons()
    }

    override fun onOpen() {
        super.onOpen()
        rebuild()
    }

    override fun tick() {
        super.tick()
        if (entries.map { it.card.server } != model.visibleCards().map { it.server }) {
            rebuild()
        }
        updateButtons()
    }

    private fun rebuild() {
        val previous = selected?.card?.server
        val cards = model.visibleCards()
        if (autoPing) {
            for (card in cards) card.ping()
        }
        entries = cards.map { ServerEntryElement(guiRenderer, it, ::select, ::joinEntry) }
        list.items = entries
        setSelected(entries.firstOrNull { it.card.server === previous })
    }

    private fun select(entry: ServerEntryElement) = setSelected(entry)

    private fun setSelected(entry: ServerEntryElement?) {
        if (selected === entry) return
        selected?.selected = false
        selected = entry
        entry?.selected = true
        updateButtons()
    }

    private fun joinEntry(entry: ServerEntryElement) {
        when (entry.card.canConnect(account.selected)) {
            ConnectError.NO_ACCOUNT -> AccountsScreen.open(guiRenderer)
            null -> join(entry.card)
            else -> Unit
        }
    }

    private fun direct() {
        if (account.selected == null) {
            AccountsScreen.open(guiRenderer)
            return
        }
        DirectConnectScreen.open(guiRenderer)
    }

    private fun editSelected() {
        val server = selected?.card?.server as? ErosServer ?: return
        ServerEditScreen.open(guiRenderer, server, ::rebuild)
    }

    private fun deleteSelected() {
        val server = selected?.card?.server ?: return
        DeleteServerScreen.open(guiRenderer, server) {
            model.remove(server)
            rebuild()
        }
    }

    private fun refresh() {
        model.refresh(entries.map { it.card })
        rebuild()
    }

    private fun applyFilter() {
        model.filter = ServerFilter(hideOffline.state, hideFull.state, hideEmpty.state)
        rebuild()
    }

    private fun selectType(type: ServerType) {
        if (model.type === type) return
        model.type = type
        onlineTab.selected = type === ServerTypes.CUSTOM
        lanTab.selected = type === ServerTypes.LAN
        rebuild()
    }

    private fun updateButtons() {
        val server = selected?.card?.server
        val error = selected?.card?.canConnect(account.selected)
        joinButton.disabled = selected == null || error == ConnectError.ALREADY_CONNECTED
        addButton.disabled = model.readOnly
        editButton.disabled = model.readOnly || server !is ErosServer
        deleteButton.disabled = model.readOnly || server == null
        refreshButton.disabled = false
    }

    private inner class TypeButton(private val key: ResourceLocation, private val type: ServerType) : ButtonElement(guiRenderer, Translated(key), false, { selectType(type) }) {
        var selected = false
            set(value) {
                if (field == value) return
                field = value
                updateText()
            }

        init {
            updateText()
        }

        private fun updateText() {
            val name = IntegratedLanguage.LANGUAGE.forceTranslate(key).message
            textElement.text = if (selected) "» $name «" else name
        }
    }

    companion object : GUIBuilder<LayoutedGUIElement<MultiplayerScreen>> {
        private const val PREFERRED_WIDTH = 420.0f

        fun open(guiRenderer: GUIRenderer) = guiRenderer.gui.push(this)

        override fun build(guiRenderer: GUIRenderer) = LayoutedGUIElement(MultiplayerScreen(guiRenderer))
    }
}
