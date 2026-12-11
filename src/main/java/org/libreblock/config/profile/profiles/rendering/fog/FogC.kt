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

package org.libreblock.config.profile.profiles.rendering.fog

import org.libreblock.config.profile.delegate.primitive.BooleanDelegate
import org.libreblock.config.profile.profiles.rendering.RenderingProfile

class FogC(profile: RenderingProfile) {

    /**
     * Enables or disables fog
     */
    var enabled by BooleanDelegate(profile, true)

    /**
     * Fogs terrain toward the sky behind it instead of the plain fog color
     */
    var improved by BooleanDelegate(profile, true)
}
