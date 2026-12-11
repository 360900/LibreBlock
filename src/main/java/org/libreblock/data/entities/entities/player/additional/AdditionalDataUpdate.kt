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

package org.libreblock.data.entities.entities.player.additional

import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.entities.player.properties.PlayerProperties
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.chat.signature.RemoteChatSession

data class AdditionalDataUpdate(
    var name: String? = null,
    var ping: Int? = null,
    var gamemode: Gamemodes? = null,
    var hasDisplayName: Boolean? = null,
    var displayName: ChatComponent? = null,
    var properties: PlayerProperties? = null,
    var team: Team? = null,
    var removeFromTeam: Boolean = false,
    var initializeChat: Boolean = false,
    var chatSession: RemoteChatSession? = null,
    var listed: Boolean? = null,
    var listPriority: Int? = null,
    var hat: Boolean? = null,
    var remove: Boolean = false,
)
