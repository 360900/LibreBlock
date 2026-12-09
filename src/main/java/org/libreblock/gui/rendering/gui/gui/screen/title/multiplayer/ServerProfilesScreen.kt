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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.profile.manager.ProfileManagers
import org.libreblock.config.profile.storage.StorageProfileManager
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.layout.ScrollListElement
import org.libreblock.gui.rendering.gui.elements.spacer.SpacerElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu

class ServerProfilesScreen(
    guiRenderer: GUIRenderer,
    private val profiles: MutableMap<ResourceLocation, String>,
) : Menu(guiRenderer, PREFERRED_WIDTH) {
    private val list = ScrollListElement(guiRenderer, ROW_HEIGHT)

    init {
        this += TextElement(guiRenderer, "modify_server.profiles.label".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 2.0f))
        this += list
        this += SpacerElement(guiRenderer, Vec2f(0.0f, 10.0f))
        this += ButtonElement(guiRenderer, "gui.done".i18n()) { guiRenderer.gui.pop() }
        list.items = ProfileManagers.map { ProfileButton(it) }
    }

    private fun cycle(manager: StorageProfileManager<*>) {
        val names = manager.profiles.keys.toList()
        val current = profiles[manager.identifier]
        val next = if (current == null) names.firstOrNull() else names.getOrNull(names.indexOf(current) + 1)
        if (next == null) {
            profiles.remove(manager.identifier)
        } else {
            profiles[manager.identifier] = next
        }
    }

    private inner class ProfileButton(
        private val manager: StorageProfileManager<*>,
    ) : ButtonElement(guiRenderer, manager.identifier.path, false, {}) {
        init {
            textElement.text = label()
        }

        override fun submit() {
            cycle(manager)
            textElement.text = label()
        }

        private fun label(): String {
            val profile = profiles[manager.identifier] ?: IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("server_profiles.default")).message
            return "${manager.identifier.path}: $profile"
        }
    }

    companion object {
        private const val PREFERRED_WIDTH = 240.0f
        private const val ROW_HEIGHT = 22.0f

        fun open(guiRenderer: GUIRenderer, profiles: MutableMap<ResourceLocation, String>) {
            guiRenderer.gui.push(ServerProfilesScreen(guiRenderer, profiles))
        }
    }
}
