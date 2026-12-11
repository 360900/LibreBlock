/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.config.profile.profiles.rendering.biome.blending

import org.libreblock.config.profile.delegate.primitive.BooleanDelegate
import org.libreblock.config.profile.delegate.primitive.IntDelegate
import org.libreblock.config.profile.delegate.types.EnumDelegate
import org.libreblock.config.profile.profiles.rendering.RenderingProfile
import org.libreblock.gui.rendering.tint.sampler.SamplingAlgorithms

class BlendingC(profile: RenderingProfile) {
    /**
     * Samples from multiple positions the biome to make the colors between biomes smoother
     */
    var enabled by BooleanDelegate(profile, true)

    /**
     * Maximum radius for sampling biomes (0..7, displayed as (2r + 1) x (2r + 1)).
     */
    var radius by IntDelegate(profile, 2, ranges = arrayOf(0..7))


    var algorithm by EnumDelegate(profile, SamplingAlgorithms.BOX, SamplingAlgorithms)
}
