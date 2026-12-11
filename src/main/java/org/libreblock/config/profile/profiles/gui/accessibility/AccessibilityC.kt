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

package org.libreblock.config.profile.profiles.gui.accessibility

import org.libreblock.config.profile.delegate.primitive.BooleanDelegate
import org.libreblock.config.profile.delegate.primitive.FloatDelegate
import org.libreblock.config.profile.profiles.gui.GUIProfile

class AccessibilityC(profile: GUIProfile) {

    /**
     * Spin speed of the menu panorama
     */
    var panoramaSpeed by FloatDelegate(profile, 1.0f, arrayOf(0.0f..1.0f))

    /**
     * Hides the yellow splash text on the title screen
     */
    var hideSplashTexts by BooleanDelegate(profile, false)

    /**
     * Uses a black background for the resource loading overlay
     */
    var monochromeLogo by BooleanDelegate(profile, false)

    /**
     * Ctrl+B cycles the narrator mode
     */
    var narratorHotkey by BooleanDelegate(profile, true)

    /**
     * Set after the first join of a server; the other players tutorial shows before that
     */
    var joinedFirstServer by BooleanDelegate(profile, false)
}
