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

import de.bixilon.kutil.cast.CastUtil.unsafeNull
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.entities.player.properties.PlayerProperties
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
    team: Team? = null,
    listed: Boolean = true,
    listPriority: Int = 0,
    hat: Boolean = true,
) : Comparable<PlayerAdditional> {
    var name by observed(name)
    var ping by observed(ping)
    var gamemode by observed(gamemode)
    var displayName by observed(displayName)
    var properties by observed(properties)
    var team by observed(team)
    var chatSession: RemoteChatSession? = null
    var validator: MessageValidator = MessageValidator.AcceptUnsigned
    var listed by observed(listed)
    var listPriority by observed(listPriority)
    var hat by observed(hat)

    /** The game mode of this player-list entry, set only by player info updates; re-adding the local player's entry replaces it (ui/spectator-menu statement 2a, other/gaps-7 statement 14). */
    var entry = ListEntry(gamemode)

    var tabDisplayName: ChatComponent = unsafeNull()
        private set

    private fun updateTabName() {
        tabDisplayName = displayName ?: ChatComponent.of(name).let { team?.formatting?.decorate(it) ?: it }
    }

    init {
        this::name.observe(this) { updateTabName() }
        this::team.observe(this) { updateTabName() }
        this::displayName.observe(this) { updateTabName() }
        updateTabName()
    }

    /** Makes this the new player-list entry of statement 11 of other/gaps-7, keeping the local game mode. */
    fun reset(name: String, properties: PlayerProperties?) {
        this.name = name
        this.properties = properties
        ping = 0
        displayName = null
        listed = false
        listPriority = 0
        hat = true
        entry = ListEntry()
    }

    override fun compareTo(other: PlayerAdditional): Int {
        if (this.entry.gamemode != other.entry.gamemode) {
            if (this.entry.gamemode == Gamemodes.SPECTATOR) {
                return -1
            }
            if (other.entry.gamemode == Gamemodes.SPECTATOR) {
                return 1
            }
        }

        this.team?.name?.nullCompare(other.team?.name)?.let { return it }

        this.name.lowercase().nullCompare(other.name.lowercase())?.let { return it }

        return 0
    }

    class ListEntry(@Volatile var gamemode: Gamemodes = Gamemodes.SURVIVAL)
}
