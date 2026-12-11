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

package org.libreblock.gui.rendering.gui.gui.screen.menu.session

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.spacer.SpacerElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.menu.session.dialog.DialogStack
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.ProtocolStates

/** Shown while the server reconfigures the connection; ticks the connection and allows leaving after 30 seconds */
class ReconfigureScreen(
    guiRenderer: GUIRenderer,
    val session: PlaySession,
) : Menu(guiRenderer) {
    private var ticks = 0
    private val disconnect = ButtonElement(guiRenderer, "menu.disconnect".i18n(), disabled = true) {
        guiRenderer.context.rendering.client?.leave(session, ChatComponent.of("connect.aborted".i18n())) ?: session.terminate()
    }

    init {
        canPop = false
        this += TextElement(guiRenderer, "connect.reconfiguring".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 1.5f))
        this += SpacerElement(guiRenderer, Vec2f(0.0f, PADDING))
        this += disconnect
        (session.connection as? NetworkConnection)?.let { connection ->
            connection::state.observe(this) { if (it != ProtocolStates.CONFIGURATION) context.queue += { close() } }
        }
    }

    private fun close() {
        guiRenderer.gui.rearrange { stack -> stack.removeAll { DialogStack.unwrap(it) === this } }
    }

    override fun tick() {
        session.deferred.tick()
        disconnect.disabled = !disconnectEnabled(++ticks)
        super.tick()
    }

    companion object {
        const val DISCONNECT_DELAY = 600
        const val PADDING = 10.0f

        fun disconnectEnabled(ticks: Int) = ticks >= DISCONNECT_DELAY

        fun open(guiRenderer: GUIRenderer, session: PlaySession) {
            guiRenderer.gui.push(ReconfigureScreen(guiRenderer, session))
        }
    }
}
