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

import org.libreblock.client.server.ServerData
import org.libreblock.client.server.ServerList
import org.libreblock.client.server.ServerPinger
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.system.window.KeyChangeTypes

/** Direct Connection (spec ui/multiplayer-realms section 3.4). */
class DirectConnectScreen(
    guiRenderer: GUIRenderer,
    private val servers: ServerList,
    var connect: (ServerData) -> Unit,
) : Menu(guiRenderer, WIDTH) {
    private val profile = guiRenderer.environment.profiles.eros.server.list
    val address = TextBoxElement(guiRenderer, profile.lastServer, maxLength = 128)
    private val join = ButtonElement(guiRenderer, tr("selectServer.select"), true) { submit() }

    override val narratesOnResize get() = true

    init {
        address.narrationName = { tr("manageServer.enterIp").plain }
        this += TextElement(guiRenderer, tr("selectServer.direct"), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
        this += TextElement(guiRenderer, tr("manageServer.enterIp"), background = null)
        this += address
        this += join
        this += ButtonElement(guiRenderer, tr("gui.cancel")) { guiRenderer.gui.pop() }
    }

    private fun tr(key: String) = ScreenText.tr(context, key)

    override fun placeRows(width: Int, height: Int) = layout(width, height)

    override val initialFocus get() = address

    override fun onOpen() {
        super.onOpen()
        updateJoin()
    }

    override fun onClose() {
        super.onClose()
        profile.lastServer = address.value
        GameOptionsManager.save()
    }

    override fun tick() {
        super.tick()
        updateJoin()
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if ((key == KeyCodes.KEY_ENTER || key == KeyCodes.KEY_KP_ENTER) && type != KeyChangeTypes.RELEASE && focusedElement === address) {
            submit()
            return true
        }
        return super.onKey(key, type)
    }

    private fun updateJoin() {
        join.disabled = !ServerData.validAddress(address.value)
    }

    private fun submit() {
        val ip = address.value
        if (!ServerData.validAddress(ip)) return
        val server = servers[ip] ?: ServerData(ServerPinger.defaultName(), ip).also {
            servers.add(it, true)
            servers.save()
        }
        guiRenderer.gui.pop()
        connect(server)
    }

    companion object {
        private const val WIDTH = 200.0f
        const val ADDRESS_Y = 116
        const val LABEL_OFFSET = ScreenSpec.FONT_HEIGHT + 3

        /** Title, address label, address box, Join and Cancel; the spec fixes the box and the buttons, the title sits in a 33 header and the label 3 above the box. */
        fun layout(width: Int, height: Int): List<ScreenSpec.Point> {
            val x = width / 2 - WIDTH.toInt() / 2
            return listOf(ScreenSpec.HeaderFooter(width, height).titleY, ADDRESS_Y - LABEL_OFFSET, ADDRESS_Y, height / 4 + 108, height / 4 + 132).map { ScreenSpec.Point(x, it) }
        }

        fun open(guiRenderer: GUIRenderer, servers: ServerList, connect: (ServerData) -> Unit) {
            guiRenderer.gui.push(DirectConnectScreen(guiRenderer, servers, connect))
        }
    }
}
