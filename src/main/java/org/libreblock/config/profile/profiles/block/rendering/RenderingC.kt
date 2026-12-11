/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.config.profile.profiles.block.rendering

import org.libreblock.config.profile.delegate.primitive.BooleanDelegate
import org.libreblock.config.profile.delegate.primitive.FloatDelegate
import org.libreblock.config.profile.profiles.block.BlockProfile
import org.libreblock.config.profile.profiles.block.rendering.entities.EntitiesC

class RenderingC(profile: BlockProfile) {

    /**
     * This option tries to do its best to fix any occurring [Moiré Patterns](https://en.wikipedia.org/wiki/Moir%C3%A9_pattern).
     * If set position based random block models are enabled
     */
    var antiMoirePattern by BooleanDelegate(profile, true)

    /**
     * Draws leaves with transparent pixels; if off, leaves are drawn in the solid layer
     */
    var cutoutLeaves by BooleanDelegate(profile, true)

    /**
     * Seconds a newly meshed section takes to fade in (0 disables the fade)
     */
    var chunkFade by FloatDelegate(profile, 0.75f, arrayOf(0.0f..2.0f))

    val entities = EntitiesC(profile)
}
