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

import org.libreblock.config.options.GameOptionsManager
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsListScreen

class GUISettingsMenu(guiRenderer: GUIRenderer) : OptionsListScreen(guiRenderer, "menu.options.gui.title") {
    private val guiProfile = guiRenderer.context.environment.profiles.gui
    private val wawlaProfile = guiProfile.hud.wawla

    init {
        fun scaleLabel(): String {
            val scale = guiProfile.scale.toInt()
            return tr("options.generic_value", tr("menu.options.gui.hud_scale"), if (scale == 0) tr("options.guiScale.auto") else "${scale}x").message
        }
        lateinit var hudScaleButton: ButtonElement
        hudScaleButton = ButtonElement(guiRenderer, scaleLabel()) {
            val next = guiProfile.scale.toInt() + 1
            guiProfile.scale = if (next > GameOptionsManager.options.maxGuiScale()) 0.0f else next.toFloat()
            hudScaleButton.textElement.text = scaleLabel()
        }
        onRelabel { hudScaleButton.textElement.text = scaleLabel() }
        big(hudScaleButton)
        big(toggleKey("menu.options.gui.force_unicode_font", { guiProfile.forceUnicodeFont }) { guiProfile.forceUnicodeFont = it })
        big(toggleKey("menu.options.gui.japanese_glyph_variants", { guiProfile.japaneseGlyphVariants }) { guiProfile.japaneseGlyphVariants = it })

        val details = with(wawlaProfile) {
            listOf(
                toggleKey("menu.options.gui.wawla_limit_reach", { limitReach }) { limitReach = it },
                toggleKey("menu.options.gui.wawla_identifier", { identifier }) { identifier = it },
                toggleKey("menu.options.gui.wawla_block", { block.enabled }) { block.enabled = it },
                toggleKey("menu.options.gui.wawla_entity", { entity.enabled }) { entity.enabled = it },
                toggleKey("menu.options.gui.wawla_entity_health", { entity.health }) { entity.health = it },
                toggleKey("menu.options.gui.wawla_entity_hand", { entity.hand }) { entity.hand = it },
            )
        }
        big(toggleKey("menu.options.gui.wawla", { wawlaProfile.enabled }) { enabled ->
            wawlaProfile.enabled = enabled
            details.forEach { it.disabled = !enabled }
        })
        for (button in details) {
            button.disabled = !wawlaProfile.enabled
            big(button)
        }
    }

    companion object : GUIBuilder<LayoutedGUIElement<GUISettingsMenu>> {
        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<GUISettingsMenu> {
            return LayoutedGUIElement(GUISettingsMenu(guiRenderer))
        }
    }
}
