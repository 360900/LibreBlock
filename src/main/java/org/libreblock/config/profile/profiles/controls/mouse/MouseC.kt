/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.config.profile.profiles.controls.mouse

import org.libreblock.config.profile.delegate.primitive.BooleanDelegate
import org.libreblock.config.profile.delegate.primitive.DoubleDelegate
import org.libreblock.config.profile.profiles.controls.ControlsProfile

class MouseC(profile: ControlsProfile) {

    /**
     * Mouse sensitivity from 0 to 1, turned into a cubic look speed (ui/options-video)
     * Controls how fast the mouse rotates the player around
     */
    var sensitivity by DoubleDelegate(profile, 0.5, arrayOf(0.0..1.0))

    /**
     * Controls how fast you scroll (e.g. in the hotbar)
     */
    var scrollSensitivity by DoubleDelegate(profile, 1.0, arrayOf(0.01..10.0))

    /**
     * Every wheel event counts as one notch, whatever its offset
     */
    var discreteScroll by BooleanDelegate(profile, false)

    var invertX by BooleanDelegate(profile, false)
    var invertY by BooleanDelegate(profile, false)
}
