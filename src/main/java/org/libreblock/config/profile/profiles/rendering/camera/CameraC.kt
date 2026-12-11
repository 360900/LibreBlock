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

package org.libreblock.config.profile.profiles.rendering.camera

import org.libreblock.config.profile.delegate.primitive.FloatDelegate
import org.libreblock.config.profile.profiles.rendering.RenderingProfile
import org.libreblock.config.profile.profiles.rendering.camera.shaking.ShakingC

class CameraC(profile: RenderingProfile) {
    val shaking = ShakingC(profile)

    /**
     * Field of view in degrees, 30 to 110
     */
    var fov by FloatDelegate(profile, 70.0f, arrayOf(30.0f..110.0f))

    /**
     * Strength of the speed, flying, item and fluid field of view changes, 0 to 1
     */
    var fovEffects by FloatDelegate(profile, 1.0f, arrayOf(0.0f..1.0f))

    /**
     * Strength of the portal and nausea screen distortion, 0 to 1
     */
    var screenEffects by FloatDelegate(profile, 1.0f, arrayOf(0.0f..1.0f))
}
