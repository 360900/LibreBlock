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
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsListScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText

/** Panorama speed, splash and loading overlay options (spec ui/title-loading, statements 4, 8 and 15). */
class AccessibilityMenu(guiRenderer: GUIRenderer) : OptionsListScreen(guiRenderer, ScreenText.tr(guiRenderer.context, "options.accessibility.title")) {
    private val profile = guiRenderer.context.environment.profiles.gui.accessibility

    init {
        val speed = tr("options.accessibility.panorama_speed").message
        small(
            slider(speed, 0.0f, 1.0f, profile.panoramaSpeed, { OptionsSpec.percent(speed, it.toDouble()) }) { profile.panoramaSpeed = it },
            toggle(tr("options.hideSplashTexts").message, { profile.hideSplashTexts }) { profile.hideSplashTexts = it },
            toggle(tr("options.monochromeLogo").message, { profile.monochromeLogo }) { profile.monochromeLogo = it },
        )
    }

    companion object : GUIBuilder<LayoutedGUIElement<AccessibilityMenu>> {
        override fun build(guiRenderer: GUIRenderer) = LayoutedGUIElement(AccessibilityMenu(guiRenderer))
    }
}
