/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.menu.options

import org.libreblock.config.options.OptionsSpec as GameOptionsSpec
import org.libreblock.data.SoundCategories
import org.libreblock.data.world.audio.MusicToasts
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsListScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.title.mods.RestartRequiredScreen
import org.lwjgl.openal.ALUtil
import org.lwjgl.openal.EnumerateAllExt.ALC_ALL_DEVICES_SPECIFIER
import org.lwjgl.system.MemoryUtil

/** Music and Sounds (spec ui/screens statement 42); LibreBlock adds its Vanilla Sounds toggle at the end. */
class MusicSettingsMenu(guiRenderer: GUIRenderer) : OptionsListScreen(guiRenderer, ScreenText.tr(guiRenderer.context, "options.sounds.title")) {
    private val volume = guiRenderer.context.environment.profiles.audio.volume
    private val resources = guiRenderer.context.environment.profiles.resources

    init {
        big(slider(SoundCategories.MASTER))
        small(*SoundCategories.entries.filter { it != SoundCategories.MASTER }.map { slider(it) }.toTypedArray())
        big(cycleOption("options.audioDevice", options.soundDevice, devices(options.soundDevice.value)) { if (it.isEmpty()) tr("options.audioDevice.default").message else GameOptionsSpec.audioDeviceLabel(it) })
        small(toggleOption("options.showSubtitles", options.showSubtitles), toggleOption("options.directionalAudio", options.directionalAudio))
        small(
            cycleOption("options.music_frequency", options.musicFrequency, FREQUENCIES) { tr("options.music_frequency.${it.lowercase()}").message },
            cycleOption("options.musicToast", options.musicToast, MusicToasts.VALUES.map { it.option }) { tr("options.musicToast.${MusicToasts.of(it).translation}").message },
        )
        small(toggle(tr("menu.options.vanilla_sounds").message, { resources.assets.vanillaSounds }) {
            resources.assets.vanillaSounds = it
            RestartRequiredScreen.open(guiRenderer)
        })
    }

    private fun slider(category: SoundCategories): SliderElement {
        val caption = tr("soundCategory.${category.name.lowercase()}").message
        return slider(caption, 0.0, 1.0, volume[category].toDouble(), { OptionsSpec.percentOrOff(caption, it, optionLabels) }) { volume[category] = it.toFloat() }
    }

    companion object : GUIBuilder<LayoutedGUIElement<MusicSettingsMenu>> {
        private val FREQUENCIES = listOf("DEFAULT", "FREQUENT", "CONSTANT")

        /** System Default, then the output devices; the stored device stays listed while it is away. */
        fun devices(stored: String): List<String> {
            val found = try {
                ALUtil.getStringList(MemoryUtil.NULL, ALC_ALL_DEVICES_SPECIFIER) ?: emptyList()
            } catch (error: Throwable) {
                emptyList()
            }
            return (listOf("", stored) + found).distinct()
        }

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<MusicSettingsMenu> {
            return LayoutedGUIElement(MusicSettingsMenu(guiRenderer))
        }
    }
}
