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
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.data.scoreboard.team.TeamFormatting
import org.libreblock.data.scoreboard.team.TeamVisibility
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.protocol.protocol.buffers.play.readNameTagVisibility
import org.libreblock.protocol.protocol.buffers.play.readTeamCollisionRule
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
    val prefix = buffer.readNbtChatComponent()
    val suffix = buffer.readNbtChatComponent()
    val nameTagVisibility = buffer.readNameTagVisibility()
    val collisionRule = buffer.readTeamCollisionRule()
    val colorId = buffer.readVarInt()
    val color: RGBColor? = ChatColors.getOrNull(colorId)?.rgb()
    private val flags = buffer.readUnsignedByte()
    val friendlyFire = flags.isBitMask(0x01)
    val canSeeInvisibleTeam = flags.isBitMask(0x02)
    val members: Set<String> = buffer.readArray(buffer.readVarInt()) { buffer.readString() }.toSet()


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
