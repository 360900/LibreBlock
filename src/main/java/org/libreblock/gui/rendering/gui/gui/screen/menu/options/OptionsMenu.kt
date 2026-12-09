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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.elements.spacer.SpacerElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.DebugMenu
import org.libreblock.gui.rendering.gui.gui.screen.title.mods.ModsPacksScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.mods.RestartRequiredScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.profile.ProfilesScreen

class OptionsMenu(guiRenderer: GUIRenderer) : Menu(guiRenderer, PREFERRED_WIDTH) {
    private val renderingProfile = guiRenderer.context.profile
    private val audioProfile = guiRenderer.context.environment.profiles.audio
    private val resourcesProfile = guiRenderer.context.environment.profiles.resources
    private val vanillaSoundsButton: ButtonElement

    init {
        this += TextElement(guiRenderer, "menu.options.title".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 2.0f))
        this += SpacerElement(guiRenderer, Vec2f(0f, 10f))

        add(
            SliderElement(guiRenderer, translate("menu.options.fov"), 60.0f, 110.0f, renderingProfile.camera.fov) { renderingProfile.camera.fov = it },
            SliderElement(guiRenderer, translate("menu.options.master_volume"), 0.0f, 100.0f, audioProfile.volume.master * 100.0f) { audioProfile.volume.master = it / 100.0f },
        )
        vanillaSoundsButton = ButtonElement(guiRenderer, formatEnabled("menu.options.vanilla_sounds", resourcesProfile.assets.vanillaSounds)) {
            resourcesProfile.assets.vanillaSounds = !resourcesProfile.assets.vanillaSounds
            vanillaSoundsButton.textElement.text = formatEnabled("menu.options.vanilla_sounds", resourcesProfile.assets.vanillaSounds)
            RestartRequiredScreen.open(guiRenderer)
        }
        this += vanillaSoundsButton
        this += SpacerElement(guiRenderer, Vec2f(0f, 10f))
        add(
            ButtonElement(guiRenderer, "menu.options.video".i18n()) { guiRenderer.gui.push(VideoSettingsMenu) },
            ButtonElement(guiRenderer, "menu.options.controls".i18n()) { guiRenderer.gui.push(ControlsSettingsMenu) },
        )
        add(
            ButtonElement(guiRenderer, "menu.options.language".i18n()) { guiRenderer.gui.push(LanguageSettingsMenu) },
            ButtonElement(guiRenderer, "menu.options.chat".i18n()) { guiRenderer.gui.push(ChatSettingsMenu) },
        )
        add(
            ButtonElement(guiRenderer, "menu.options.resource_packs".i18n()) { ModsPacksScreen.open(guiRenderer, ModsPacksScreen.Section.PACKS) },
            ButtonElement(guiRenderer, "menu.pause.options.debug".i18n()) { guiRenderer.gui.push(DebugMenu) },
        )

        this += SpacerElement(guiRenderer, Vec2f(0f, 10f))
        this += ButtonElement(guiRenderer, "profiles.title".i18n()) { ProfilesScreen.open(guiRenderer) }
        this += ButtonElement(guiRenderer, "menu.options.done".i18n()) { guiRenderer.gui.pop() }
    }

    companion object : GUIBuilder<LayoutedGUIElement<OptionsMenu>> {
        private const val PREFERRED_WIDTH = 310.0f

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<OptionsMenu> {
            return LayoutedGUIElement(OptionsMenu(guiRenderer))
        }
    }
}
