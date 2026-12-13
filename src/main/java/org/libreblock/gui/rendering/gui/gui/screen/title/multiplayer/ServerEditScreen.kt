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
import org.libreblock.client.server.ServerPinger
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.narrator.CycleNarration
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec

/** Add and Edit server (spec ui/multiplayer-realms section 3.3). */
class ServerEditScreen(
    guiRenderer: GUIRenderer,
    server: ServerData? = null,
    private val onDone: (ServerData) -> Unit = {},
) : Menu(guiRenderer, WIDTH) {
    private var policy = server?.resourcePackPolicy ?: ServerData.ResourcePackPolicy.PROMPT

    val name = TextBoxElement(guiRenderer, server?.name ?: ServerPinger.translate("selectServer.defaultName").message, ServerPinger.translate("selectServer.defaultName").message, maxLength = 32)
    val address = TextBoxElement(guiRenderer, server?.ip ?: "", maxLength = 128)
    val resourcePack = ButtonElement(guiRenderer, policyText()) { policy = policy.next(); updatePolicy() }
    val done = ButtonElement(guiRenderer, "gui.done".i18n(), disabled = true) { save() }

    override val narratesOnResize get() = true

    init {
        name.narrationName = { ServerPinger.translate("manageServer.enterName").plain }
        address.narrationName = { ServerPinger.translate("manageServer.enterIp").plain }
        resourcePack.cycle = { CycleNarration(ServerPinger.translate("manageServer.resourcePack").plain, ServerPinger.translate(policy.key).plain, ServerPinger.translate(policy.next().key).plain) }
        this += TextElement(guiRenderer, (if (server == null) "manageServer.add.title" else "manageServer.edit.title").i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
        this += label("manageServer.enterName")
        this += name
        this += label("manageServer.enterIp")
        this += address
        this += resourcePack
        this += done
        this += ButtonElement(guiRenderer, "gui.cancel".i18n()) { guiRenderer.gui.pop() }
    }

    private fun label(key: String) = TextElement(guiRenderer, ServerPinger.translate(key), background = null)

    private fun policyText(): ChatComponent = BaseComponent(ServerPinger.translate("manageServer.resourcePack"), ": ", ServerPinger.translate(policy.key))

    private fun updatePolicy() {
        resourcePack.textElement.text = policyText()
    }

    override fun placeRows(width: Int, height: Int) = layout(width, height)

    override fun onOpen() {
        super.onOpen()
        updateDone()
        focus(name)
    }

    override fun tick() {
        super.tick()
        updateDone()
    }

    private fun updateDone() {
        done.disabled = !ServerData.validAddress(address.value)
    }

    private fun save() {
        if (!ServerData.validAddress(address.value)) return
        val server = ServerData(name.value.ifEmpty { ServerPinger.translate("selectServer.defaultName").message }, address.value)
        server.resourcePackPolicy = policy
        onDone(server)
        guiRenderer.gui.pop()
    }

    companion object {
        private const val WIDTH = 200.0f
        const val NAME_Y = 66
        const val ADDRESS_Y = 106

        /** Title, name label and box, address label and box, resource pack policy, Done and Cancel; the spec fixes the boxes and the buttons, the title sits in a 33 header and each label 3 above its box. */
        fun layout(width: Int, height: Int): List<ScreenSpec.Point> {
            val x = width / 2 - WIDTH.toInt() / 2
            val label = DirectConnectScreen.LABEL_OFFSET
            return listOf(ScreenSpec.HeaderFooter(width, height).titleY, NAME_Y - label, NAME_Y, ADDRESS_Y - label, ADDRESS_Y, height / 4 + 72, height / 4 + 114, height / 4 + 138).map { ScreenSpec.Point(x, it) }
        }

        fun open(guiRenderer: GUIRenderer, server: ServerData? = null, onDone: (ServerData) -> Unit = {}) {
            guiRenderer.gui.push(ServerEditScreen(guiRenderer, server, onDone))
        }
    }
}
