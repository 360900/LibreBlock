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

package org.libreblock.config.profile.profiles.rendering.overlay.weather

import org.libreblock.config.profile.delegate.primitive.BooleanDelegate
import org.libreblock.config.profile.delegate.primitive.IntDelegate
import org.libreblock.config.profile.profiles.rendering.RenderingProfile

class WeatherC(profile: RenderingProfile) {

    /**
     * Enables rain overlay
     */
    var rain by BooleanDelegate(profile, true)

    /**
     * Enables snow overlay
     */
    var snow by BooleanDelegate(profile, true)

    /**
     * Weather sheet and rain splash radius in blocks
     */
    var radius by IntDelegate(profile, 10, arrayOf(3..10))
}
