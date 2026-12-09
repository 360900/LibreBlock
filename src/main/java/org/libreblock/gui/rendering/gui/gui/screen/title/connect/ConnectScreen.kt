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

package org.libreblock.gui.rendering.gui.gui.screen.title.connect

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.spacer.SpacerElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates

class ConnectScreen(
    guiRenderer: GUIRenderer,
    val session: PlaySession,
    private val onCancel: () -> Unit = { session.terminate() },
) : Menu(guiRenderer) {
    val status = TextElement(guiRenderer, session.state, background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))

    init {
        this += TextElement(guiRenderer, "session.dialog.connecting.header".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 2.0f))
        this += SpacerElement(guiRenderer, Vec2f(0.0f, 20.0f))
        this += status
        this += SpacerElement(guiRenderer, Vec2f(0.0f, 20.0f))
        this += ButtonElement(guiRenderer, "general.cancel".i18n()) { onCancel() }

        session::state.observe(this) { state ->
            if (state == PlaySessionStates.PLAYING) return@observe
            context.queue += { status.text = state }
        }
    }

    fun cancel() = onCancel()

    companion object {
        fun open(guiRenderer: GUIRenderer, session: PlaySession, onCancel: (() -> Unit)? = null) {
            guiRenderer.gui.clear()
            guiRenderer.gui.push(ConnectScreen(guiRenderer, session, onCancel ?: { session.terminate() }))
        }
    }
}
