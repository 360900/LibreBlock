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

import org.libreblock.client.resourcepack.PackService
import org.libreblock.gui.rendering.accessibility.AccessibilityEffects
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsListScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import kotlin.math.roundToInt

/** Narrator and accessibility options (ui/social-accessibility 2.3 and 3; panorama, splash and loading overlay from ui/title-loading statements 4, 8 and 15). */
class AccessibilityMenu(guiRenderer: GUIRenderer) : OptionsListScreen(guiRenderer, ScreenText.tr(guiRenderer.context, "options.accessibility.title")) {
    private val profiles = guiRenderer.context.environment.profiles
    private val profile = profiles.gui.accessibility
    private val narrator = context.narrator
    private val narratorButton = ButtonElement(guiRenderer, "") { narrator.change(narrator.mode.next()); syncNarrator() }

    init {
        val hud = profiles.gui.hud
        val camera = profiles.rendering.camera
        val glint = profiles.rendering.glint
        val light = profiles.rendering.light
        val outline = profiles.block.outline
        val sky = profiles.rendering.sky
        small(
            narratorButton,
            toggle(tr("options.accessibility.narrator_hotkey").message, { profile.narratorHotkey }) { profile.narratorHotkey = it },
            toggle(tr("options.showSubtitles").message, { hud.subtitles }) { hud.subtitles = it },
            toggle(tr("options.accessibility.high_contrast").message, { PackService.highContrast }) { PackService.highContrast = it },
            toggle(tr("options.accessibility.high_contrast_block_outline").message, { outline.highContrast }) { outline.highContrast = it },
            toggle(tr("options.monochromeLogo").message, { profile.monochromeLogo }) { profile.monochromeLogo = it },
            linear("options.damageTiltStrength", camera.shaking.damageTilt) { camera.shaking.damageTilt = it },
            linear("options.screenEffectScale", camera.screenEffects) { camera.screenEffects = it },
            quadratic("options.fovEffectScale", camera.fovEffects) { camera.fovEffects = it },
            quadratic("options.darknessEffectScale", light.darknessScale) { light.darknessScale = it },
            linear("options.glintSpeed", glint.speed) { glint.speed = it },
            linear("options.glintStrength", glint.strength) { glint.strength = it },
            slider(tr("options.notifications.display_time").message, 5.0f, 100.0f, hud.notificationDisplayTime * 10.0f, { OptionsSpec.notificationTime(it.roundToInt() / 10.0) }) { hud.notificationDisplayTime = it.roundToInt() / 10.0f },
            toggle(tr("options.hideLightningFlashes").message, { sky.hideLightningFlash }) { sky.hideLightningFlash = it },
            linear("options.accessibility.panorama_speed", profile.panoramaSpeed, false) { profile.panoramaSpeed = it },
            toggle(tr("options.hideSplashTexts").message, { profile.hideSplashTexts }) { profile.hideSplashTexts = it },
        )
        syncNarrator()
    }

    private fun linear(key: String, value: Float, off: Boolean = true, set: (Float) -> Unit) = tr(key).message.let { caption -> slider(caption, 0.0f, 1.0f, value, { if (off) OptionsSpec.percentOrOff(caption, it.toDouble()) else OptionsSpec.percent(caption, it.toDouble()) }, set) }

    /** Darkness effect and FOV effects store the square of the slider position. */
    private fun quadratic(key: String, value: Float, set: (Float) -> Unit) = tr(key).message.let { caption ->
        slider(caption, 0.0f, 1.0f, AccessibilityEffects.quadraticSlider(value), { OptionsSpec.percentOrOff(caption, AccessibilityEffects.quadratic(it).toDouble()) }) { set(AccessibilityEffects.quadratic(it)) }
    }

    fun syncNarrator() {
        narratorButton.textElement.text = OptionsSpec.generic(tr("options.narrator").message, tr(if (narrator.backend.active) narrator.mode.key else "options.narrator.notavailable").message)
    }

    companion object : GUIBuilder<LayoutedGUIElement<AccessibilityMenu>> {
        override fun build(guiRenderer: GUIRenderer) = LayoutedGUIElement(AccessibilityMenu(guiRenderer))
    }
}
