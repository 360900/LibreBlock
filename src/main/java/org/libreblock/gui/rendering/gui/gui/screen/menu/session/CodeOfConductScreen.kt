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
package org.libreblock.gui.rendering.gui.gui.screen.menu.session

import org.libreblock.client.server.ServerData
import org.libreblock.client.server.ServerList
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.checkbox.SwitchElement
import org.libreblock.gui.rendering.gui.elements.text.MessageAreaElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.ConnectScreen
import org.libreblock.gui.rendering.gui.widgets.CheckboxLayout
import org.libreblock.modding.event.events.KickEvent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.configuration.AcceptCodeOfConductC2SP

/** The code of conduct prompt (spec ui/multiplayer-realms section 7.3); Esc does nothing. */
class CodeOfConductScreen(
    guiRenderer: GUIRenderer,
    private val session: PlaySession,
    codeOfConduct: String,
) : Menu(guiRenderer, 2 * 150.0f + 8.0f, columnMargin = 8.0f) {
    private val hash = ServerData.codeOfConductHash(codeOfConduct)

    /** The title, a line feed and the conduct text (ui/narration 49). */
    override val narrationTitle = text("multiplayer.codeOfConduct.title").plain + "\n" + codeOfConduct
    val check = SwitchElement(guiRenderer, text("multiplayer.codeOfConduct.check"), parent = null) {}
    val acknowledge = ButtonElement(guiRenderer, text("gui.acknowledge")) { acknowledge() }
    val disconnect = ButtonElement(guiRenderer, text("menu.disconnect")) { disconnect() }

    val message = MessageAreaElement(guiRenderer, ChatComponent.plain(codeOfConduct, null, restricted = true), space = SPACE, fill = true)

    init {
        canPop = false
        this += TextElement(guiRenderer, TextComponent(text("multiplayer.codeOfConduct.title").message).bold(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
        this += message
        this += check
        add(acknowledge, disconnect)
    }

    /** One centred column. */
    override fun placeRows(width: Int, height: Int): List<ScreenSpec.Point> {
        val box = message.size.y.toInt()
        val top = (height - box - COLUMN) / 2
        val message = top + TITLE + GAP + PADDING
        val check = message + box + PADDING + GAP
        return listOf(
            ScreenSpec.Point(0, top),
            ScreenSpec.Point(SPACE / 2, message),
            ScreenSpec.Point((width - this.check.size.x.toInt()) / 2, check),
            ScreenSpec.Point((width - BUTTONS) / 2, check + CheckboxLayout.BOX + GAP),
        )
    }

    /** Keeps a connecting or reconfiguring screen directly below this one ticking, as long as it is still there. */
    override fun tick() {
        below()?.tick()
        super.tick()
    }

    private fun below(): Element? {
        val order = guiRenderer.gui.elementOrder
        val index = order.indexOfFirst { (it as? LayoutedGUIElement<*>)?.layout === this }
        if (index < 0) return null
        val layout = (order.getOrNull(index + 1) as? LayoutedGUIElement<*>)?.layout
        return layout?.takeIf { it is ConnectScreen || it is ReconfigureScreen } as? Element
    }

    private fun text(key: String): ChatComponent = ScreenText.tr(context, key)

    private fun acknowledge() {
        session.connection.send(AcceptCodeOfConductC2SP())
        canPop = true
        guiRenderer.gui.elementOrder.find { (it as? LayoutedGUIElement<*>)?.layout === this }?.let { guiRenderer.gui.pop(it) }
        store(if (check.state) hash else 0)
    }

    private fun disconnect() {
        store(0)
        session.events.fire(KickEvent(session, text("multiplayer.disconnect.code_of_conduct")))
        session.terminate()
    }

    private fun store(hash: Int) {
        val server = session.server ?: return
        server.acceptedCodeOfConduct = hash
        ServerList.saveSingle(server)
    }

    companion object {
        /** What the text box leaves free of the screen's width and height. */
        private const val SPACE = 100
        private const val GAP = 8
        private const val PADDING = 12
        private const val TITLE = 9
        private const val BUTTONS = 2 * 150 + GAP
        /** The column's height without the text box. */
        private const val COLUMN = TITLE + 2 * PADDING + CheckboxLayout.BOX + ScreenSpec.BUTTON_HEIGHT + 3 * GAP

        /** Accepts at once when the server entry stored this text's hash; false when the prompt is needed. */
        fun accept(session: PlaySession, codeOfConduct: String): Boolean {
            check(!session.codeOfConduct) { "Duplicate code of conduct" }
            session.codeOfConduct = true
            val server = session.server ?: return false
            if (server.acceptedCodeOfConduct != ServerData.codeOfConductHash(codeOfConduct)) return false
            session.connection.send(AcceptCodeOfConductC2SP())
            return true
        }

        fun open(guiRenderer: GUIRenderer, session: PlaySession, codeOfConduct: String) {
            guiRenderer.gui.push(CodeOfConductScreen(guiRenderer, session, codeOfConduct))
        }
    }
}
