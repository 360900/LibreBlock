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

import org.libreblock.data.SoundCategories
import org.libreblock.data.world.audio.MusicFrequencies
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsListScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.title.mods.RestartRequiredScreen

/** Music and Sounds (spec ui/screens statement 42); LibreBlock adds its Vanilla Sounds toggle at the end. */
class MusicSettingsMenu(guiRenderer: GUIRenderer) : OptionsListScreen(guiRenderer, ScreenText.tr(guiRenderer.context, "options.sounds.title")) {
    private val audio = guiRenderer.context.environment.profiles.audio
    private val volume = audio.volume
    private val resources = guiRenderer.context.environment.profiles.resources

    init {
        big(slider(SoundCategories.MASTER))
        small(*SoundCategories.entries.filter { it != SoundCategories.MASTER }.map { slider(it) }.toTypedArray())
        small(frequency())
        small(toggle(tr("menu.options.vanilla_sounds").message, { resources.assets.vanillaSounds }) {
            resources.assets.vanillaSounds = it
            RestartRequiredScreen.open(guiRenderer)
        })
    }

    private fun slider(category: SoundCategories): SliderElement {
        val caption = tr("soundCategory.${category.name.lowercase()}").message
        return slider(caption, 0.0f, 1.0f, volume[category], { OptionsSpec.percentOrOff(caption, it.toDouble()) }) { volume[category] = it }
    }

    private fun frequency(): ButtonElement {
        val caption = tr("options.music_frequency").message
        fun text() = OptionsSpec.generic(caption, tr("options.music_frequency.${audio.musicFrequency.name.lowercase()}").message)
        lateinit var button: ButtonElement
        button = ButtonElement(guiRenderer, text()) {
            audio.musicFrequency = MusicFrequencies.VALUES[(audio.musicFrequency.ordinal + 1) % MusicFrequencies.VALUES.size]
            button.textElement.text = text()
        }
        return button
    }

    companion object : GUIBuilder<LayoutedGUIElement<MusicSettingsMenu>> {

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<MusicSettingsMenu> {
            return LayoutedGUIElement(MusicSettingsMenu(guiRenderer))
        }
    }
}
