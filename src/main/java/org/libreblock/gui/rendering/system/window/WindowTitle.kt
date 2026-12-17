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

package org.libreblock.gui.rendering.system.window

import org.libreblock.client.server.ServerData
import org.libreblock.terminal.RunConfiguration

object WindowTitle {
    enum class ConnectionType(val translationKey: String) {
        SINGLEPLAYER("title.singleplayer"),
        REALMS("title.multiplayer.realms"),
        LAN("title.multiplayer.lan"),
        OTHER("title.multiplayer.other"),
    }

    /** The program name, `*` when the client brand reports a modified client (any brand but vanilla), a space and the version name (other/client-lifecycle-telemetry statement 28). */
    fun name(modified: Boolean, version: String, name: String = RunConfiguration.APPLICATION_NAME) = name + (if (modified) "*" else "") + " " + version

    fun connection(local: Boolean, published: Boolean, server: ServerData?) = when {
        local && !published -> ConnectionType.SINGLEPLAYER
        server?.isRealm == true -> ConnectionType.REALMS
        local || server?.isLan == true -> ConnectionType.LAN
        else -> ConnectionType.OTHER
    }

    fun format(
        connection: ConnectionType? = null,
        name: String = RunConfiguration.APPLICATION_NAME,
        translate: (String) -> String = { it },
    ): String {
        if (connection == null) return name
        return "$name - ${translate(connection.translationKey)}"
    }
}
