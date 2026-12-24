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
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.spacer.SpacerElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates

/** Shown from the start of a reconfiguration until the next login; ticks the connection and allows leaving after 30 seconds */
class ReconfigureScreen(
    guiRenderer: GUIRenderer,
    val session: PlaySession,
) : Menu(guiRenderer) {
    private var ticks = 0
    private val disconnect = ButtonElement(guiRenderer, ScreenText.tr(context, "menu.disconnect"), disabled = true) {
        guiRenderer.context.rendering.client?.leave(session, ScreenText.tr(context, "connect.aborted")) ?: session.terminate()
    }

    init {
        canPop = false
        this += TextElement(guiRenderer, ScreenText.tr(context, "connect.reconfiguring"), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
        this += SpacerElement(guiRenderer, Vec2f(0.0f, PADDING))
        this += disconnect
        session::state.observe(this) { if (it == PlaySessionStates.SPAWNING) context.queue += { close() } }
    }

    /** The terrain loading screen takes the place of this one, unless the session is not drawn yet or still joins. */
    private fun close() {
        if (context.session === session && !guiRenderer.joining) return
        guiRenderer.gui.remove(this)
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
            val screen = ReconfigureScreen(guiRenderer, session)
            if (guiRenderer.context.session !== session || guiRenderer.joining) guiRenderer.gui.push(screen) else guiRenderer.gui.replace(screen)
        }
    }
}
