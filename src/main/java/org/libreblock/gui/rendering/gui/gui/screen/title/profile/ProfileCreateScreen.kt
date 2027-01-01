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

package org.libreblock.gui.rendering.gui.gui.screen.title.profile

import org.libreblock.client.profile.ProfileService
import org.libreblock.config.profile.profiles.Profile
import org.libreblock.config.profile.storage.StorageProfileManager
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText

class ProfileCreateScreen(
    guiRenderer: GUIRenderer,
    private val manager: StorageProfileManager<*>,
    private val onCreate: (Profile) -> Unit,
) : Menu(guiRenderer, PREFERRED_WIDTH) {
    private val name = TextBoxElement(
        guiRenderer,
        "",
        translated("general.dialog.profile.create.name.placeholder"),
        maxLength = 32,
        onChangeCallback = { updateCreate() },
    )
    private val createButton = ButtonElement(guiRenderer, "general.dialog.profile.create.create_button".i18n(), true) { create() }
    private val cancelButton = ButtonElement(guiRenderer, ScreenText.tr(context, "gui.cancel")) { guiRenderer.gui.pop() }

    init {
        this += TextElement(guiRenderer, "general.dialog.profile.create.title".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 2.0f))
        this += TextElement(guiRenderer, "general.dialog.profile.create.description".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
        this += TextElement(guiRenderer, translated("general.dialog.profile.create.type.label") + ": " + profileManagerName(manager), background = null)
        this += TextElement(guiRenderer, "general.dialog.profile.create.name.label".i18n(), background = null)
        name.narrationName = { translated("general.dialog.profile.create.name.label") }
        this += name
        add(cancelButton, createButton)
    }

    override fun onOpen() {
        super.onOpen()
        name.value = ""
        updateCreate()
        focus(name)
    }

    private fun updateCreate() {
        createButton.disabled = !ProfileService.canCreate(manager, name.value)
    }

    private fun create() {
        val profile = ProfileService.create(manager, name.value) ?: return
        onCreate(profile)
        guiRenderer.gui.pop()
    }

    companion object {
        private const val PREFERRED_WIDTH = 260.0f
    }
}

private fun translated(key: String): String = IntegratedLanguage.LANGUAGE.forceTranslate(libreblock(key)).message
