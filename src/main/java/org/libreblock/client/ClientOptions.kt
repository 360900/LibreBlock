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

package org.libreblock.client

object ClientOptions {
    var skipTitle = false

    /** The launch flag that disables multiplayer on the title screen (other/gaps-5 statement 33.1). */
    var disableMultiplayer = false

    /** The offline developer launch option: no account service is asked for the account property set or profile (other/gaps-5 statement 40). */
    var offlineDeveloperMode = false
}
