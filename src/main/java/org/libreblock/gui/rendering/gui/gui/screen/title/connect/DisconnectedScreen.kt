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
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.spacer.SpacerElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu

class DisconnectedScreen(
    guiRenderer: GUIRenderer,
    val titleText: ChatComponent,
    val reasonText: ChatComponent,
    retry: (() -> Unit)?,
    back: () -> Unit,
) : Menu(guiRenderer) {
    init {
        this += TextElement(guiRenderer, titleText, background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 2.0f))
        this += TextElement(guiRenderer, reasonText, background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
        this += SpacerElement(guiRenderer, Vec2f(0.0f, 20.0f))
        if (retry != null) {
            this += ButtonElement(guiRenderer, "session.kick.reconnect_button".i18n()) { retry() }
        }
        this += ButtonElement(guiRenderer, "disconnect.back".i18n()) { back() }
    }

    companion object {
        fun open(guiRenderer: GUIRenderer, title: ChatComponent, reason: ChatComponent, retry: (() -> Unit)?, back: () -> Unit) {
            guiRenderer.gui.clear()
            guiRenderer.gui.push(DisconnectedScreen(guiRenderer, title, reason, retry, back))
        }
    }
}
