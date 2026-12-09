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

import org.libreblock.config.profile.profiles.eros.server.entries.AbstractServer
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu

class DeleteServerScreen(
    guiRenderer: GUIRenderer,
    private val server: AbstractServer,
    private val onDelete: () -> Unit,
) : Menu(guiRenderer) {
    init {
        add(TextElement(guiRenderer, "selectServer.deleteQuestion".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 1.5f)))
        add(TextElement(guiRenderer, IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("selectServer.deleteWarning"), server.name), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER)))
        add(ButtonElement(guiRenderer, "selectServer.deleteButton".i18n()) {
            onDelete()
            guiRenderer.gui.pop()
        })
        add(ButtonElement(guiRenderer, "gui.cancel".i18n()) { guiRenderer.gui.pop() })
    }

    companion object {
        fun open(guiRenderer: GUIRenderer, server: AbstractServer, onDelete: () -> Unit) {
            guiRenderer.gui.push(DeleteServerScreen(guiRenderer, server, onDelete))
        }
    }
}
