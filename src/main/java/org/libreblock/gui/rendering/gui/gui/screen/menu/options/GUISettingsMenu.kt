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

import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.buttons.BooleanDelegateButton
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsListScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText

class GUISettingsMenu(guiRenderer: GUIRenderer) : OptionsListScreen(guiRenderer, ScreenText.tr(guiRenderer.context, "menu.options.gui.title")) {
    private val guiProfile = guiRenderer.context.environment.profiles.gui
    private val wawlaProfile = guiProfile.hud.wawla

    init {
        fun scaleLabel() = "${tr("menu.options.gui.hud_scale").message}: ${guiProfile.scale.toInt().coerceIn(1, 4)}x"
        lateinit var hudScaleButton: ButtonElement
        hudScaleButton = ButtonElement(guiRenderer, scaleLabel()) {
            val currentIndex = HUD_SCALE_OPTIONS.indexOf(guiProfile.scale).let { if (it == -1) 0 else it }
            val nextIndex = (currentIndex + 1) % HUD_SCALE_OPTIONS.size
            guiProfile.scale = HUD_SCALE_OPTIONS[nextIndex]
            hudScaleButton.textElement.text = scaleLabel()
        }
        big(hudScaleButton)
        big(BooleanDelegateButton(guiRenderer, "menu.options.gui.force_unicode_font".i18n(), delegate = guiProfile::forceUnicodeFont))
        big(BooleanDelegateButton(guiRenderer, "menu.options.gui.japanese_glyph_variants".i18n(), delegate = guiProfile::japaneseGlyphVariants))

        val details = with(wawlaProfile) {
            listOf(
                toggle(tr("menu.options.gui.wawla_limit_reach").message, { limitReach }) { limitReach = it },
                toggle(tr("menu.options.gui.wawla_identifier").message, { identifier }) { identifier = it },
                toggle(tr("menu.options.gui.wawla_block").message, { block.enabled }) { block.enabled = it },
                toggle(tr("menu.options.gui.wawla_entity").message, { entity.enabled }) { entity.enabled = it },
                toggle(tr("menu.options.gui.wawla_entity_health").message, { entity.health }) { entity.health = it },
                toggle(tr("menu.options.gui.wawla_entity_hand").message, { entity.hand }) { entity.hand = it },
            )
        }
        big(toggle(tr("menu.options.gui.wawla").message, { wawlaProfile.enabled }) { enabled ->
            wawlaProfile.enabled = enabled
            details.forEach { it.disabled = !enabled }
        })
        for (button in details) {
            button.disabled = !wawlaProfile.enabled
            big(button)
        }
    }

    companion object : GUIBuilder<LayoutedGUIElement<GUISettingsMenu>> {
        private val HUD_SCALE_OPTIONS = listOf(1.0f, 2.0f, 3.0f, 4.0f)

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<GUISettingsMenu> {
            return LayoutedGUIElement(GUISettingsMenu(guiRenderer))
        }
    }
}
