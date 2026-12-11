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


package org.libreblock.gui.rendering.gui.gui.screen.menu.session.dialog

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.spacer.SpacerElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.PauseMenu
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.singleplayer.SingleplayerSessions

/** Explains that dialogs come from the server; Back returns to the screen below */
class DialogWarningScreen(
    guiRenderer: GUIRenderer,
    session: PlaySession,
) : Menu(guiRenderer) {

    init {
        this += TextElement(guiRenderer, "menu.custom_screen_info.title".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 1.5f))
        this += TextElement(guiRenderer, "menu.custom_screen_info.contents".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
        this += SpacerElement(guiRenderer, Vec2f(0.0f, 20.0f))
        val local = SingleplayerSessions.manager(session) != null
        add(
            ButtonElement(guiRenderer, (if (local) "menu.returnToMenu" else "menu.disconnect").i18n()) {
                if (local) return@ButtonElement PauseMenu.leaveWorld(guiRenderer)
                val reason = ChatComponent.of("menu.custom_screen_info.disconnect".i18n())
                guiRenderer.context.rendering.client?.leave(session, reason) ?: session.terminate()
            },
            ButtonElement(guiRenderer, "gui.back".i18n()) { guiRenderer.gui.pop() },
        )
    }

    companion object {
        fun open(guiRenderer: GUIRenderer, session: PlaySession) {
            guiRenderer.gui.push(DialogWarningScreen(guiRenderer, session))
        }
    }
}
