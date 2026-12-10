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

package org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer

import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.singleplayer.SingleplayerWorld
import org.libreblock.singleplayer.WorldStore

class EditWorldScreen(
    guiRenderer: GUIRenderer,
    private val world: SingleplayerWorld,
    private val store: WorldStore = WorldStore(),
) : Menu(guiRenderer, PREFERRED_WIDTH) {
    private val nameBox = TextBoxElement(guiRenderer, world.name, world.name, maxLength = 64, onChangeCallback = { updateDone() })
    private val folder = TextElement(guiRenderer, TextComponent("${IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("editWorld.folder")).message}: ${store.directory(world)}").color(ChatColors.GRAY), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
    private val doneButton = ButtonElement(guiRenderer, "editWorld.done".i18n()) { save() }
    private val cancelButton = ButtonElement(guiRenderer, "gui.cancel".i18n()) { guiRenderer.gui.pop() }

    init {
        this += TextElement(guiRenderer, "editWorld.title".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 2.0f))
        this += nameBox
        this += folder
        add(doneButton, cancelButton)
        updateDone()
    }

    override fun tick() {
        super.tick()
        updateDone()
    }

    private fun updateDone() {
        doneButton.disabled = nameBox.value.isBlank()
    }

    private fun save() {
        val name = nameBox.value.trim()
        if (name.isEmpty()) return
        store.rename(world, name)
        guiRenderer.gui.pop()
    }

    companion object {
        private const val PREFERRED_WIDTH = 320.0f

        fun open(guiRenderer: GUIRenderer, world: SingleplayerWorld, store: WorldStore = WorldStore()) {
            guiRenderer.gui.push(EditWorldScreen(guiRenderer, world, store))
        }
    }
}
