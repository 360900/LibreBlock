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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.assets.pack.PackSources
import org.libreblock.client.resourcepack.PackService
import org.libreblock.config.options.GameOption
import org.libreblock.data.entities.entities.vehicle.AbstractMinecart
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.accessibility.AccessibilityEffects
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.popper.Popper
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsListScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText

/**
 * Accessibility Settings (spec ui/screens statement 46, ui/social-accessibility 2.3 and 3): every row sits on its `options.txt` entry.
 * The Accessibility Guide footer button is left out: no spec names its address.
 */
class AccessibilityMenu(guiRenderer: GUIRenderer) : OptionsListScreen(guiRenderer, ScreenText.tr(guiRenderer.context, "options.accessibility.title")) {

    init {
        small(
            narratorOption(),
            ButtonElement(guiRenderer, tr("options.controls")) { guiRenderer.gui.push(ControlsSettingsMenu(guiRenderer)) },
            toggleOption("options.showSubtitles", options.showSubtitles),
            highContrast(),
            intOption("options.accessibility.menu_background_blurriness", options.menuBackgroundBlurriness, 0, 10),
            textBackgroundOpacityOption(),
            cycleOption("options.accessibility.text_background", options.backgroundForChatOnly, listOf(true, false)) { tr(if (it) "options.accessibility.text_background.chat" else "options.accessibility.text_background.everywhere").message },
            chatOpacityOption(),
            lineSpacingOption(),
            chatDelayOption(),
            tr("options.notifications.display_time").message.let { caption -> steppedOption(options.notificationDisplayTime, 5, 100, 10.0) { OptionsSpec.generic(caption, "${OptionsSpec.decimals(it, 1)}x") } },
            toggleOption("options.viewBobbing", options.bobView),
            unitOption("options.screenEffectScale", options.screenEffectScale),
            quadratic("options.fovEffectScale", options.fovEffectScale),
            quadratic("options.darknessEffectScale", options.darknessEffectScale),
            unitOption("options.damageTiltStrength", options.damageTiltStrength),
            unitOption("options.glintSpeed", options.glintSpeed),
            unitOption("options.glintStrength", options.glintStrength),
            toggleOption("options.hideLightningFlashes", options.hideLightningFlashes),
            toggleOption("options.darkMojangStudiosBackgroundColor", options.darkMojangStudiosBackground),
            unitOption("options.accessibility.panorama_speed", options.panoramaScrollSpeed, OptionsSpec::percent),
            toggleOption("options.hideSplashTexts", options.hideSplashTexts),
            toggleOption("options.accessibility.narrator_hotkey", options.narratorHotkey),
            toggleOption("options.rotateWithMinecart", options.rotateWithMinecart).apply { disabled = context.session?.features?.contains(AbstractMinecart.MINECART_IMPROVEMENTS) != true },
            toggleOption("options.accessibility.high_contrast_block_outline", options.highContrastBlockOutline),
        )
    }

    /** Darkness Pulsing and FOV Effects store the square of the slider position. */
    private fun quadratic(key: String, option: GameOption<Double>) = tr(key).message.let { caption ->
        slider(caption, 0.0f, 1.0f, AccessibilityEffects.quadraticSlider(option.value.toFloat()), { OptionsSpec.percentOrOff(caption, AccessibilityEffects.quadratic(it).toDouble()) }) { option.set(AccessibilityEffects.quadratic(it).toDouble()) }
    }

    /** High Contrast switches the built-in pack; without that pack the button is inactive and says why (data/resource-packs rule 28). */
    private fun highContrast(): ButtonElement {
        val caption = tr("options.accessibility.high_contrast").message
        val available = PackService.repository[PackSources.HIGH_CONTRAST] != null
        lateinit var button: ButtonElement
        button = TooltipButton(OptionsSpec.onOff(caption, options.highContrast.value), if (available) null else tr("options.accessibility.high_contrast.error.tooltip")) {
            PackService.highContrast = !options.highContrast.value
            button.textElement.text = OptionsSpec.onOff(caption, options.highContrast.value)
        }
        button.disabled = !available
        return button
    }

    private inner class TooltipButton(text: String, val tooltip: ChatComponent?, onSubmit: () -> Unit) : ButtonElement(guiRenderer, text, onSubmit = onSubmit) {
        private var popper: TextPopper? = null

        override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
            if (tooltip != null && popper == null) popper = TextPopper(guiRenderer, absolute, tooltip, widget = Popper.widget(this, position, absolute)).apply { show() }
            return super.onMouseEnter(position, absolute)
        }

        override fun onMouseLeave(): Boolean {
            popper?.let { guiRenderer.popper -= it }
            popper = null
            return super.onMouseLeave()
        }
    }

    companion object : GUIBuilder<LayoutedGUIElement<AccessibilityMenu>> {
        override fun build(guiRenderer: GUIRenderer) = LayoutedGUIElement(AccessibilityMenu(guiRenderer))
    }
}
