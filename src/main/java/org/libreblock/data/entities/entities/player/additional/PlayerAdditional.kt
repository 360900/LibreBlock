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

import de.bixilon.kutil.observer.DataObserver.Companion.observed
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.entities.player.properties.PlayerProperties
import org.libreblock.data.scoreboard.ScoreboardManager
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.chat.signature.MessageValidator
import org.libreblock.data.chat.signature.RemoteChatSession
import org.libreblock.util.KUtil.nullCompare

class PlayerAdditional(
    name: String,
    ping: Int = -1,
    gamemode: Gamemodes = Gamemodes.SURVIVAL,
    displayName: ChatComponent? = null,
    properties: PlayerProperties? = null,
    listed: Boolean = true,
    listPriority: Int = 0,
    hat: Boolean = true,
    private val scoreboard: ScoreboardManager? = null,
) : Comparable<PlayerAdditional> {
    var name by observed(name)
    var ping by observed(ping)
    var gamemode by observed(gamemode)
    var displayName by observed(displayName)
    var properties by observed(properties)
    val team get() = scoreboard?.getTeam(name)
    var chatSession: RemoteChatSession? = null
    var validator: MessageValidator = MessageValidator.AcceptUnsigned
    var listed by observed(listed)
    var listPriority by observed(listPriority)
    var hat by observed(hat)

    /** Read on every use, so a team update (other/gaps-7 statement 7.3) shows at once. */
    val tabDisplayName: ChatComponent get() = tabName(displayName, name, team)

    override fun compareTo(other: PlayerAdditional): Int {
        if (this.gamemode != other.gamemode) {
            if (this.gamemode == Gamemodes.SPECTATOR) {
                return -1
            }
            if (other.gamemode == Gamemodes.SPECTATOR) {
                return 1
            }
        }

        this.team?.name?.nullCompare(other.team?.name)?.let { return it }

        this.name.lowercase().nullCompare(other.name.lowercase())?.let { return it }

        return 0
    }

    companion object {
        /** The [displayName] a server gave, else the [name] as [team] decorates it. */
        fun tabName(displayName: ChatComponent?, name: String, team: Team?): ChatComponent = displayName ?: ChatComponent.of(name).let { team?.formatting?.decorate(it) ?: it }
    }
}
