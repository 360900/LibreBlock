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

package org.libreblock.config.profile.profiles.rendering.sky.cloud

import org.libreblock.config.profile.delegate.primitive.BooleanDelegate
import org.libreblock.config.profile.delegate.primitive.FloatDelegate
import org.libreblock.config.profile.delegate.primitive.IntDelegate
import org.libreblock.config.profile.profiles.rendering.RenderingProfile

class CloudC(profile: RenderingProfile) {

    /**
     * Renders clouds
     */
    var enabled by BooleanDelegate(profile, true)

    /**
     * Renders clouds flat and not 3d
     */
    var flat by BooleanDelegate(profile, false)

    /**
     * Moves the clouds; they stay where they are while it is off
     */
    var movement by BooleanDelegate(profile, true)

    /**
     * Max height of the clouds above the camera in blocks: higher ones are drawn lower. No limit from [UNLIMITED_DISTANCE] on
     */
    var maxDistance by FloatDelegate(profile, UNLIMITED_DISTANCE)


    /**
     * Cloud range in chunks
     */
    var range by IntDelegate(profile, 128, arrayOf(2..128))

    /**
     * Number of cloud layers on top of each other
     */
    var layers by IntDelegate(profile, 1, arrayOf(0..10))

    companion object {
        const val UNLIMITED_DISTANCE = 200.0f
    }
}
