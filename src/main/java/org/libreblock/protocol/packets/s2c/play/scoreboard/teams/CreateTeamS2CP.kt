/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.packets.s2c.play.scoreboard.teams

import de.bixilon.kutil.bit.BitByte.isBitMask
import de.bixilon.kutil.collections.CollectionUtil.toSynchronizedSet
import org.libreblock.data.scoreboard.NameTagVisibilities
import org.libreblock.data.scoreboard.TeamCollisionRules
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.data.scoreboard.team.TeamFormatting
import org.libreblock.data.scoreboard.team.TeamVisibility
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.modding.event.events.scoreboard.team.TeamCreateEvent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class CreateTeamS2CP(
    val name: String,
    buffer: PlayInByteBuffer,
) : TeamsS2CP {
    val displayName = buffer.readNbtChatComponent()
    lateinit var prefix: ChatComponent
        private set
    lateinit var suffix: ChatComponent
        private set
    var friendlyFire = false
        private set
    var canSeeInvisibleTeam = false
        private set
    var collisionRule = TeamCollisionRules.NEVER
        private set
    var nameTagVisibility = NameTagVisibilities.ALWAYS
        private set
    var color: RGBColor? = null
        private set
    val members: Set<String>


    init {
        buffer.readUnsignedByte().let {
            this.friendlyFire = it.isBitMask(0x01)
            this.canSeeInvisibleTeam = it.isBitMask(0x02)
        }

        this.nameTagVisibility = buffer.readString().let { if (it.isBlank()) NameTagVisibilities.ALWAYS else NameTagVisibilities[it] }
        this.collisionRule = TeamCollisionRules[buffer.readString()]
        this.color = ChatColors.getOrNull(buffer.readVarInt())?.rgb()

        prefix = buffer.readNbtChatComponent()
        suffix = buffer.readNbtChatComponent()

        members = buffer.readArray(buffer.readVarInt()) { buffer.readString() }.toSet()
    }


    override fun handle(session: PlaySession) {
        val visibility = TeamVisibility(canSeeInvisibleTeam, nameTagVisibility)
        val formatting = TeamFormatting(displayName, prefix, suffix, color)
        val team = Team(
            name = name,
            formatting = formatting,
            friendlyFire = friendlyFire,
            collisions = collisionRule,
            visibility = visibility,
            members = members.toSynchronizedSet(),
        )
        session.scoreboard.teams[name] = team

        for (member in members) {
            session.tabList.name[member]?.team = team
        }

        session.scoreboard.updateScoreTeams(team, members)

        session.events.fire(TeamCreateEvent(session, team))
    }

    override fun log(reducedLog: Boolean) {
        if (reducedLog) {
            return
        }
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Team create (name=$name, prefix=$prefix, suffix=$suffix, friendlyFire=$friendlyFire, canSeeInvisibleTeam=$canSeeInvisibleTeam, collisionRule=$collisionRule, nameTagVisibility=$nameTagVisibility, color=${color}§r, members=$members)" }
    }
}
