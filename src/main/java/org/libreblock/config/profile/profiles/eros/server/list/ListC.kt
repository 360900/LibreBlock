/*
 * LibreBlock
 * Copyright (C) 2020-2022 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.config.profile.profiles.eros.server.list

import org.libreblock.config.profile.delegate.primitive.BooleanDelegate
import org.libreblock.config.profile.delegate.types.StringDelegate
import org.libreblock.config.profile.profiles.eros.ErosProfile

class ListC(profile: ErosProfile) {
    /**
     * Opens the server list without the multiplayer safety warning
     */
    var skipMultiplayerWarning by BooleanDelegate(profile, false)

    /**
     * Address last typed into the direct connection screen
     */
    var lastServer by StringDelegate(profile, "")

    /**
     * Hides the addresses of LAN servers
     */
    var hideServerAddress by BooleanDelegate(profile, false)
}
