/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation

import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.EscapeHandler
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.util.system.SystemUtil
import java.net.URL

/** The untrusted link confirmation (spec ui/multiplayer-realms section 8.6). */
class URLConfirmationDialog(
    guiRenderer: GUIRenderer,
    val url: URL,
    private val onDone: () -> Unit = {},
) : Menu(guiRenderer, 3 * 100.0f + 2 * 4.0f, columnMargin = 4.0f), EscapeHandler {

    init {
        this += TextElement(guiRenderer, "chat.link.confirm".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
        this += TextElement(guiRenderer, TextComponent(url.toString()), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
        this += TextElement(guiRenderer, TextComponent(IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("chat.link.warning")).message, color = WARNING), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
        add(
            ButtonElement(guiRenderer, "gui.yes".i18n()) {
                SystemUtil.api?.openURL(url)
                close()
            },
            ButtonElement(guiRenderer, "chat.copy".i18n()) {
                SystemUtil.api?.setClipboard(url.toString())
                close()
            },
            ButtonElement(guiRenderer, "gui.no".i18n()) { close() },
        )
    }

    fun close() {
        guiRenderer.gui.pop()
        onDone()
    }

    override fun onEscape() = close()

    fun show() = guiRenderer.gui.push(this)

    private companion object {
        val WARNING = RGBAColor(0xFF, 0xCC, 0xCC, 0xFF)
    }
}
