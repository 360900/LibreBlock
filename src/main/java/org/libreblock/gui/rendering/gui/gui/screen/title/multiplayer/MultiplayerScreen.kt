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

import org.libreblock.client.server.LANServerListener
import org.libreblock.client.server.ServerConnector
import org.libreblock.client.server.ServerData
import org.libreblock.client.server.ServerList
import org.libreblock.client.server.ServerPingState
import org.libreblock.client.server.ServerPinger
import org.libreblock.config.key.KeyCodes
import org.libreblock.gui.narrator.NarratorChannels
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.layout.ScrollListElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.title.account.AccountsScreen
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.system.window.KeyChangeTypes

/** The server list (spec ui/multiplayer-realms sections 2.4 to 2.9, 5 and 6). */
class MultiplayerScreen(
    guiRenderer: GUIRenderer,
    private val autoPing: Boolean = true,
    val servers: ServerList = ServerList(),
) : Menu(guiRenderer, WIDTH, columnMargin = SPACING, buttonYMargin = SPACING) {
    private val profile = guiRenderer.environment.profiles.eros.server.list
    private val account = guiRenderer.environment.profiles.account
    private val pinger = ServerPinger()
    private var lan = LANServerListener()
    private val list = ScrollListElement(guiRenderer, ServerListEntry.ROW_HEIGHT, ServerListEntry.ROW_WIDTH)
    private val header = LANHeaderElement(guiRenderer, this)
    private var initialized = false
    private var open = false

    var entries: List<ServerListEntry> = emptyList()
        private set
    var selected: ServerListEntry? = null
        private set

    var join: (ServerData) -> Unit = { ServerConnector.connect(guiRenderer, it, fromList = true) }

    private val relabels = ArrayList<() -> Unit>()
    private var labels = ScreenText.revision

    val joinButton = button("selectServer.select") { selected?.let(::join) }
    val directButton = button("selectServer.direct") { DirectConnectScreen.open(guiRenderer, servers) { join(it) } }
    val addButton = button("selectServer.add") { ServerEditScreen.open(guiRenderer, null, ::add) }
    val editButton = button("selectServer.edit") { editSelected() }
    val deleteButton = button("selectServer.delete") { deleteSelected() }
    val refreshButton = button("selectServer.refresh") { refresh() }
    val backButton = button("gui.back") { guiRenderer.gui.pop() }

    init {
        this += TextElement(guiRenderer, tr(TITLE), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER)).also { relabels += { it.text = tr(TITLE) } }
        relabels += header::relabel
        list.onSelect = { setSelected(it as ServerListEntry?) }
        this += list
        add(joinButton, directButton, addButton)
        add(editButton, deleteButton, refreshButton, backButton)
        updateButtons()
    }

    override fun forceSilentApply() {
        super.forceSilentApply()
        list.fit(size.y - HEADER - FOOTER, 0)
    }

    override fun placeRows(width: Int, height: Int) = layout(width, height, list.size.x.toInt())

    /** The list is filled before the initial focus, which can then land on its first row. */
    override fun onOpen() {
        open = true
        relabel()
        if (!initialized) refresh() else rebuild()
        super.onOpen()
    }

    /** The screen is kept between openings: after a resource reload (a language change) it reads its labels again. */
    private fun relabel() {
        if (labels == ScreenText.revision) return
        labels = ScreenText.revision
        for (relabel in relabels) relabel()
    }

    override fun onHide() {
        super.onHide()
        leave()
    }

    override fun onClose() {
        super.onClose()
        leave()
    }

    private fun tr(key: String) = ScreenText.tr(context, key)

    private fun button(key: String, onSubmit: () -> Unit) = ButtonElement(guiRenderer, tr(key), onSubmit = onSubmit).also { relabels += { it.textElement.text = tr(key) } }

    private fun leave() {
        open = false
        lan.stop()
        pinger.cancel()
        for (entry in entries) (entry as? ServerEntryElement)?.release()
    }

    /** Starts over like a new screen: reloads `servers.dat`, resets the pings and restarts LAN discovery. */
    fun refresh() {
        leave()
        initialized = true
        open = true
        servers.load()
        lan = LANServerListener()
        if (listenLAN) lan.start()
        setSelected(null)
        list.scrollToTop()
        rebuild()
    }

    private val listenLAN get() = guiRenderer.environment.profiles.other.listenLAN

    private fun rebuild() {
        val previous = selected
        val hideAddress = profile.hideServerAddress
        val saved = servers.visible.mapIndexed { index, server -> ServerEntryElement(guiRenderer, this, server, index, servers.size) }
        val discovered = lan.take().map { LANEntryElement(guiRenderer, this, it, hideAddress) }
        entries = if (listenLAN) saved + header + discovered else saved
        list.items = entries
        setSelected(entries.firstOrNull { it.same(previous) })
        pingVisible()
    }

    private fun ServerListEntry.same(other: ServerListEntry?) = when {
        other == null -> false
        this is ServerEntryElement && other is ServerEntryElement -> server === other.server
        this is LANEntryElement && other is LANEntryElement -> server == other.server
        else -> this === other
    }

    private fun pingVisible() {
        if (!autoPing) return
        for ((index, entry) in entries.withIndex()) {
            if (entry !is ServerEntryElement || entry.server.state != ServerPingState.INITIAL || !list.isVisible(index)) continue
            pinger.ping(entry.server, save = { context.queue += { save() } })
        }
    }

    override fun tick() {
        super.tick()
        pinger.tick()
        if (lan.dirty) found() else pingVisible()
        updateButtons()
    }

    private fun found() {
        val known = entries.mapNotNullTo(HashSet()) { (it as? LANEntryElement)?.server }
        rebuild()
        for ((index, entry) in entries.withIndex()) {
            if (entry !is LANEntryElement || entry.server in known || !list.isVisible(index)) continue
            context.narrator.say(NarratorChannels.SYSTEM_QUEUED, ScreenText.tr(context, "multiplayer.lan.server_found", entry.server.motd).plain)
        }
    }

    fun select(entry: ServerListEntry) {
        setSelected(entry)
        list.reveal(entry)
    }

    private fun setSelected(entry: ServerListEntry?) {
        if (selected === entry) return
        selected?.selected = false
        selected = entry
        entry?.selected = true
        updateButtons()
    }

    fun join(entry: ServerListEntry) {
        val server = when (entry) {
            is ServerEntryElement -> entry.server
            is LANEntryElement -> ServerData(entry.server.motd, entry.server.address, ServerData.Kinds.LAN)
            else -> return
        }
        join(server)
    }

    private fun join(server: ServerData) {
        if (account.selected == null) {
            AccountsScreen.open(guiRenderer)
            return
        }
        join.invoke(server)
    }

    /** Saves the list; the rows follow what another client changed in it. */
    fun save() {
        servers.save()
        if (open && entries.mapNotNull { (it as? ServerEntryElement)?.server } != servers.visible) rebuild()
    }

    fun swap(from: Int, to: Int) {
        if (from !in 0 until servers.size || to !in 0 until servers.size) return
        servers.swap(from, to)
        rebuild()
        setSelected(entries.getOrNull(to))
        selected?.let { list.scrollTo(it) }
    }

    /** The rows a changed list builds show the state of an old protocol's answer. */
    private fun changed() {
        for (server in servers.visible) server.iconPending = false
    }

    private fun add(server: ServerData) {
        val hidden = servers.unhide(server.ip)
        if (hidden != null) hidden.copyNameIconFrom(server) else servers.add(server, false)
        servers.save()
        changed()
    }

    private fun editSelected() {
        val server = (selected as? ServerEntryElement)?.server ?: return
        ServerEditScreen.open(guiRenderer, server) {
            server.name = it.name
            server.ip = it.ip
            server.resourcePackPolicy = it.resourcePackPolicy
            server.resetPing()
            if (server !in servers.visible) servers.add(server, false) // another client deleted it meanwhile
            servers.save()
            changed()
        }
    }

    private fun deleteSelected() {
        val server = (selected as? ServerEntryElement)?.server ?: return
        DeleteServerScreen.open(guiRenderer, server.name) {
            servers.remove(server)
            servers.save()
            changed()
            setSelected(null)
        }
    }

    private fun updateButtons() {
        val selected = selected
        joinButton.disabled = selected == null || !selected.joinable
        editButton.disabled = selected !is ServerEntryElement
        deleteButton.disabled = selected !is ServerEntryElement
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type == KeyChangeTypes.RELEASE) return super.onKey(key, type)
        if (key == KeyCodes.KEY_F5) {
            refresh()
            return true
        }
        val selected = selected
        if (selected is ServerEntryElement && focusedElement.let { it == null || it === list } && guiRenderer.isKeyDown(ModifierKeys.SHIFT) && (key == KeyCodes.KEY_UP || key == KeyCodes.KEY_DOWN)) {
            swap(selected.index, if (key == KeyCodes.KEY_UP) selected.index - 1 else selected.index + 1)
            return true
        }
        if (focusedElement === list && selected != null && selected.joinable && (key == KeyCodes.KEY_ENTER || key == KeyCodes.KEY_KP_ENTER || key == KeyCodes.KEY_SPACE)) {
            join(selected)
            return true
        }
        return super.onKey(key, type)
    }

    companion object : GUIBuilder<LayoutedGUIElement<MultiplayerScreen>> {
        private const val SPACING = 4.0f
        private const val TITLE = "multiplayer.title"
        private const val WIDTH = 3 * 100.0f + 2 * SPACING
        const val HEADER = 33
        const val FOOTER = 60

        /** Title in the 33 header, the list between header and footer with its rows centred, and the two button rows stacked 4 apart in the centre of the 60 footer (spec ui/multiplayer-realms 2.4, 2.5; ui/screens 2, 3). */
        fun layout(width: Int, height: Int, listWidth: Int): List<ScreenSpec.Point> {
            val frame = ScreenSpec.HeaderFooter(width, height, HEADER, FOOTER)
            val buttons = frame.footerY(2 * ScreenSpec.BUTTON_HEIGHT + SPACING.toInt())
            val x = frame.centerX(WIDTH.toInt())
            val rowLeft = width / 2 - ServerListEntry.ROW_WIDTH / 2
            return listOf(
                ScreenSpec.Point(x, frame.titleY),
                ScreenSpec.Point(rowLeft - (listWidth - ServerListEntry.ROW_WIDTH) / 2, HEADER),
                ScreenSpec.Point(x, buttons),
                ScreenSpec.Point(x, buttons + ScreenSpec.BUTTON_HEIGHT + SPACING.toInt()),
            )
        }

        /** Opens a new server list; [reopen] the one a join left, as it was. */
        fun open(guiRenderer: GUIRenderer, reopen: Boolean = false) {
            if (!reopen) guiRenderer.gui[this].layout.initialized = false
            guiRenderer.gui.push(this)
        }

        override fun build(guiRenderer: GUIRenderer) = LayoutedGUIElement(MultiplayerScreen(guiRenderer))
    }
}
