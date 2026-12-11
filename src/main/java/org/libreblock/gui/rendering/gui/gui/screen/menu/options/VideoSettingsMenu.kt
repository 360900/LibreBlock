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

import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.DebugMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsListScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.title.profile.ProfilesScreen
import kotlin.math.roundToInt

/** Video Settings (spec ui/screens statement 40) with the options LibreBlock has; its debug and profile screens sit at the end. */
class VideoSettingsMenu(guiRenderer: GUIRenderer) : OptionsListScreen(guiRenderer, ScreenText.tr(guiRenderer.context, "options.videoTitle")) {
    private val rendering = guiRenderer.context.profile
    private val block = guiRenderer.environment.profiles.block
    private val window = guiRenderer.context.window

    init {
        header(tr("options.video.display"))
        small(
            toggle(tr("options.fullscreen").message, { window.fullscreen }) { window.fullscreen = it },
            ButtonElement(guiRenderer, tr("menu.options.video.gui")) { guiRenderer.gui.push(GUISettingsMenu) },
            slider(tr("options.gamma").message, 0.0f, 1.0f, rendering.light.gamma, { OptionsSpec.brightness(it.toDouble()) }) { rendering.light.gamma = it },
        )
        header(tr("options.video.quality"))
        small(
            slider(tr("options.biomeBlendRadius").message, 0.0f, 7.0f, rendering.biome.blending.radius.toFloat(), { biomeBlend(it.roundToInt()) }) { rendering.biome.blending.radius = it.roundToInt() },
            slider(tr("options.renderDistance").message, 2.0f, 32.0f, block.viewDistance.toFloat(), { OptionsSpec.chunks(tr("options.renderDistance").message, it.roundToInt()) }) { block.viewDistance = it.roundToInt() },
            ButtonElement(guiRenderer, tr("menu.options.video.clouds")) { guiRenderer.gui.push(CloudSettingsMenu) },
            toggle(tr("menu.options.video.fog").message, { rendering.fog.enabled }) { rendering.fog.enabled = it },
            toggle(tr("menu.options.video.fullbright").message, { rendering.light.fullbright }) { rendering.light.fullbright = it },
        )
        header(tr("options.video.preferences"))
        small(
            toggle(tr("options.viewBobbing").message, { rendering.camera.shaking.walking }) { rendering.camera.shaking.walking = it },
            toggle(tr("menu.options.video.dynamic_fov").message, { rendering.camera.fovEffects > 0.0f }) { rendering.camera.fovEffects = if (it) 1.0f else 0.0f },
            ButtonElement(guiRenderer, tr("menu.pause.options.debug")) { guiRenderer.gui.push(DebugMenu) },
            ButtonElement(guiRenderer, tr("profiles.title")) { ProfilesScreen.open(guiRenderer) },
        )
    }

    private fun biomeBlend(value: Int): String {
        val key = OptionsSpec.biomeBlendKey(value)
        val label = ScreenText.trOrNull(context, key)?.message ?: "${2 * value + 1}x${2 * value + 1}"
        return OptionsSpec.generic(tr("options.biomeBlendRadius").message, label)
    }

    companion object : GUIBuilder<LayoutedGUIElement<VideoSettingsMenu>> {

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<VideoSettingsMenu> {
            return LayoutedGUIElement(VideoSettingsMenu(guiRenderer))
        }
    }
}
