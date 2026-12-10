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

package org.libreblock.gui.rendering.gui.gui.screen.menu.options

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.SoundCategories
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

class MusicSettingsMenu(guiRenderer: GUIRenderer) : Menu(guiRenderer, PREFERRED_WIDTH) {
    private val volume = guiRenderer.context.environment.profiles.audio.volume

    init {
        this += TextElement(guiRenderer, "menu.options.music.title".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 2.0f))
        this += SpacerElement(guiRenderer, Vec2f(0f, 10f))

        this += slider(SoundCategories.MASTER)
        add(slider(SoundCategories.MUSIC), slider(SoundCategories.RECORD))
        add(slider(SoundCategories.WEATHER), slider(SoundCategories.BLOCK))
        add(slider(SoundCategories.HOSTILE), slider(SoundCategories.NEUTRAL))
        add(slider(SoundCategories.PLAYER), slider(SoundCategories.AMBIENT))
        add(slider(SoundCategories.VOICE), slider(SoundCategories.UI))

        this += SpacerElement(guiRenderer, Vec2f(0f, 10f))
        this += ButtonElement(guiRenderer, "menu.options.done".i18n()) { guiRenderer.gui.pop() }
    }

    private fun slider(category: SoundCategories) = SliderElement(
        guiRenderer,
        translate(if (category == SoundCategories.MASTER) "menu.options.master_volume" else "menu.options.music.${category.name.lowercase()}"),
        0.0f,
        100.0f,
        volume[category] * 100.0f,
    ) { volume[category] = it / 100.0f }

    companion object : GUIBuilder<LayoutedGUIElement<MusicSettingsMenu>> {
        private const val PREFERRED_WIDTH = 310.0f

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<MusicSettingsMenu> {
            return LayoutedGUIElement(MusicSettingsMenu(guiRenderer))
        }
    }
}
