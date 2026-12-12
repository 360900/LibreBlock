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

package org.libreblock.config.profile.profiles.other.singleplayer

import org.libreblock.config.profile.delegate.primitive.BooleanDelegate
import org.libreblock.config.profile.delegate.primitive.IntDelegate
import org.libreblock.config.profile.profiles.other.OtherProfile

class SingleplayerC(profile: OtherProfile) {

    /**
     * The player accepted downloading the singleplayer server and its licence terms
     */
    var eula by BooleanDelegate(profile, false)

    /**
     * Maximum heap of the singleplayer server in MiB; 0 chooses it from the system memory
     */
    var memory by IntDelegate(profile, 0, arrayOf(0..0, 512..65536))
}
