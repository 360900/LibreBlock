/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */


package org.libreblock.gui.rendering.gui.gui.screen.menu.options

import org.libreblock.client.resourcepack.PackService
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.language.LanguageUtil.languages
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.layout.ScrollListElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu

class LanguageSettingsMenu(guiRenderer: GUIRenderer) : Menu(guiRenderer, PREFERRED_WIDTH) {
    private val profile = guiRenderer.context.environment.profiles.eros.general
    private val title = TextElement(guiRenderer, "menu.options.language.title".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 2.0f))
    private val done = ButtonElement(guiRenderer, "menu.options.done".i18n()) { guiRenderer.gui.pop() }
    private val buttons = guiRenderer.context.environment.assets.languages().entries.sortedBy { it.key }.map { (code, info) -> LanguageButton(code, info.toString()) }

    init {
        val list = ScrollListElement(guiRenderer, ROW_HEIGHT)
        list.items = buttons
        this += title
        this += list
        this += done
        buttons.find { it.code.equals(profile.language, ignoreCase = true) }?.let { it.selected = true; list.scrollTo(it) }
    }

    private fun select(code: String) {
        val changed = profile.language != code
        profile.language = code
        IntegratedLanguage.load(code)
        if (changed) PackService.run { PackService.reloads.reload() }
        for (button in buttons) button.selected = button.code == code
        title.text = "menu.options.language.title".i18n()
        done.textElement.text = "menu.options.done".i18n()
    }

    private inner class LanguageButton(val code: String, val name: String) : ButtonElement(guiRenderer, name, false, { select(code) }) {
        var selected = false
            set(value) {
                field = value
                textElement.text = if (value) "» $name «" else name
            }
    }

    companion object : GUIBuilder<LayoutedGUIElement<LanguageSettingsMenu>> {
        private const val PREFERRED_WIDTH = 220.0f
        private const val ROW_HEIGHT = 24.0f

        override fun build(guiRenderer: GUIRenderer) = LayoutedGUIElement(LanguageSettingsMenu(guiRenderer))
    }
}
