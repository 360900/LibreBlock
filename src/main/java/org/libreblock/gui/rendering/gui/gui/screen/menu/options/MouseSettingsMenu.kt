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

import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsListScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.input.controls.MouseTurn
import org.libreblock.input.controls.ScrollInput
import kotlin.math.roundToInt

/** Mouse Settings, a child of Controls (spec ui/screens statement 43, ui/controls statements 30 and 35). */
class MouseSettingsMenu(guiRenderer: GUIRenderer) : OptionsListScreen(guiRenderer, ScreenText.tr(guiRenderer.context, "options.mouse_settings.title")) {
    private val mouse = guiRenderer.context.environment.profiles.controls.mouse
    private val gui = guiRenderer.context.environment.profiles.gui

    init {
        val sensitivity = tr("options.sensitivity").message
        val wheel = tr("options.mouseWheelSensitivity").message
        small(
            slider(sensitivity, 0.0f, 1.0f, mouse.sensitivity.toFloat(), { sensitivityLabel(sensitivity, it.toDouble()) }) { mouse.sensitivity = it.toDouble() },
            slider(wheel, -200.0f, 100.0f, ScrollInput.wheelSlider(mouse.scrollSensitivity).toFloat(), { OptionsSpec.generic(wheel, ScrollInput.wheelLabel(ScrollInput.wheelSensitivity(it.roundToInt())), optionLabels) }) { mouse.scrollSensitivity = ScrollInput.wheelSensitivity(it.roundToInt()) },
            toggle(tr("options.discrete_mouse_scroll").message, { mouse.discreteScroll }) { mouse.discreteScroll = it },
            toggle(tr("options.invertMouseX").message, { mouse.invertX }) { mouse.invertX = it },
            toggle(tr("options.invertMouseY").message, { mouse.invertY }) { mouse.invertY = it },
            toggle(tr("options.allowCursorChanges").message, { gui.allowCursorChanges }) { gui.allowCursorChanges = it },
        )
    }

    /** Statement 30: the min and max translations at the ends, else the percent label of 200 × s. */
    private fun sensitivityLabel(caption: String, value: Double): String {
        val percent = MouseTurn.sensitivityPercent(value) ?: return OptionsSpec.generic(caption, tr(if (value == 0.0) "options.sensitivity.min" else "options.sensitivity.max").message, optionLabels)
        return optionLabels.tr("options.percent_value", caption, percent)
    }
}
