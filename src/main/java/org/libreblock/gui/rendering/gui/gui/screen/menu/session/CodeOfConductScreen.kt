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
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.configuration.AcceptCodeOfConductC2SP

class CodeOfConductScreen(
    guiRenderer: GUIRenderer,
    session: PlaySession,
    codeOfConduct: String,
) : Menu(guiRenderer) {

    init {
        this += TextElement(guiRenderer, ChatComponent.of(codeOfConduct), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
        this += SpacerElement(guiRenderer, Vec2f(0.0f, 10.0f))
        this += ButtonElement(guiRenderer, "gui.ok".i18n()) {
            session.connection.send(AcceptCodeOfConductC2SP())
            guiRenderer.gui.pop()
        }
        this += ButtonElement(guiRenderer, "gui.cancel".i18n()) {
            session.terminate()
        }
    }

    companion object {
        fun open(guiRenderer: GUIRenderer, session: PlaySession, codeOfConduct: String) {
            guiRenderer.gui.push(CodeOfConductScreen(guiRenderer, session, codeOfConduct))
        }
    }
}
