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
import org.libreblock.config.profile.profiles.rendering.sky.cloud.CloudC
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.elements.spacer.SpacerElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import kotlin.math.roundToInt

class CloudSettingsMenu(guiRenderer: GUIRenderer) : OptionsScreenMenu(guiRenderer, PREFERRED_WIDTH) {
    private val cloudProfile = guiRenderer.context.profile.sky.clouds

    private val cloudsEnabledButton: ButtonElement
    private val cloudsFlatButton: ButtonElement
    private val cloudsMovementButton: ButtonElement
    private val maxDistanceSlider: SliderElement
    private val layersSlider: SliderElement

    init {
        this += TextElement(guiRenderer, label("menu.options.clouds.title"), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 2.0f))
        this += SpacerElement(guiRenderer, Vec2f(0.0f, 10.0f))

        cloudsEnabledButton = ButtonElement(guiRenderer, enabled("menu.options.clouds.enabled", cloudProfile.enabled)) {
            cloudProfile.enabled = !cloudProfile.enabled
            cloudsEnabledButton.textElement.text = enabled("menu.options.clouds.enabled", cloudProfile.enabled)
            updateDisabledStates()
        }
        this += cloudsEnabledButton

        cloudsFlatButton = ButtonElement(guiRenderer, enabled("menu.options.clouds.flat", cloudProfile.flat)) {
            cloudProfile.flat = !cloudProfile.flat
            cloudsFlatButton.textElement.text = enabled("menu.options.clouds.flat", cloudProfile.flat)
        }
        this += cloudsFlatButton

        cloudsMovementButton = ButtonElement(guiRenderer, enabled("menu.options.clouds.movement", cloudProfile.movement)) {
            cloudProfile.movement = !cloudProfile.movement
            cloudsMovementButton.textElement.text = enabled("menu.options.clouds.movement", cloudProfile.movement)
        }
        this += cloudsMovementButton

        maxDistanceSlider = SliderElement(guiRenderer, "", 0.0, CloudC.UNLIMITED_DISTANCE.toDouble(), cloudProfile.maxDistance.toDouble(), ::formatDistance) {
            cloudProfile.maxDistance = it.toFloat()
        }
        this += maxDistanceSlider

        layersSlider = SliderElement(guiRenderer, "", 1.0, 3.0, cloudProfile.layers.toDouble(), ::formatLayers) {
            cloudProfile.layers = it.roundToInt()
        }
        this += layersSlider

        this += SpacerElement(guiRenderer, Vec2f(0.0f, 10.0f))
        this += ButtonElement(guiRenderer, label("menu.options.done")) { guiRenderer.gui.pop() }

        updateDisabledStates()
    }

    private fun label(key: String): ChatComponent = ScreenText.tr(context, key)

    private fun enabled(key: String, value: Boolean): ChatComponent = BaseComponent(label(key), TextComponent(": "), label(if (value) "options.on" else "options.off"))

    override fun reloadLabels() {
        maxDistanceSlider.refreshText()
        layersSlider.refreshText()
        forceSilentApply()
    }

    private fun formatDistance(value: Double): String {
        val distance = if (value >= CloudC.UNLIMITED_DISTANCE) label("menu.options.clouds.max_distance.unlimited").message else value.roundToInt().toString()
        return "${label("menu.options.clouds.max_distance").message}: $distance"
    }

    private fun formatLayers(value: Double): String = "${label("menu.options.clouds.layers").message}: ${value.roundToInt()}"

    private fun updateDisabledStates() {
        val cloudsDisabled = !cloudProfile.enabled
        cloudsFlatButton.disabled = cloudsDisabled
        cloudsMovementButton.disabled = cloudsDisabled
        maxDistanceSlider.disabled = cloudsDisabled
        layersSlider.disabled = cloudsDisabled
    }

    companion object : GUIBuilder<LayoutedGUIElement<CloudSettingsMenu>> {
        private const val PREFERRED_WIDTH = 200.0f

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<CloudSettingsMenu> {
            return LayoutedGUIElement(CloudSettingsMenu(guiRenderer))
        }
    }
}
