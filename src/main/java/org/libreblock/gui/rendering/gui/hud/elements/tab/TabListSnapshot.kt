/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.hud.elements.tab

import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.scoreboard.ScoreboardPositions
import org.libreblock.data.scoreboard.team.TeamFormatting
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.play.scoreboard.format.NumberFormat
import org.libreblock.protocol.packets.s2c.play.scoreboard.objective.CreateObjectiveS2CP
import org.libreblock.singleplayer.SingleplayerSessions
import java.util.UUID

/**
 * The player list at one moment: packets go on changing the entries on their own thread while a frame looks at them and another thread draws them.
 * [rows] are those that are shown, in their order; null while there is no list to show.
 */
internal class TabListSnapshot private constructor(val header: ChatComponent, val footer: ChatComponent, val objective: Objective?, val rows: List<Row>?) {

    class Objective(val source: Any, val unit: CreateObjectiveS2CP.ObjectiveUnits, val format: NumberFormat?) {
        val hearts get() = unit == CreateObjectiveS2CP.ObjectiveUnits.HEARTS
    }

    class Score(val value: Int, val format: NumberFormat?)

    /** What an entry was when the list was read; all that the order depends on is in here, as a sort breaks when it changes meanwhile */
    class Entry(val uuid: UUID, val source: PlayerAdditional) {
        val name = source.name
        val displayName = source.displayName
        val ping = source.ping
        val spectator = source.gamemode == Gamemodes.SPECTATOR
        val hat = source.hat
        val priority = source.listPriority
        val properties = source.properties
        val teamName: String?

        /** Of the team, whose own a packet can change at any time */
        val formatting: TeamFormatting?

        init {
            val team = source.team
            teamName = team?.name
            formatting = team?.formatting?.copy()
        }

        val tabName get() = PlayerAdditional.tabName(displayName, name, formatting)
    }

    class Row(val entry: Entry, val score: Score?)

    companion object {
        private const val MAX_ENTRIES = 80
        private val ORDER = compareByDescending<Entry> { it.priority }
            .thenBy { it.spectator }
            .thenBy { it.teamName ?: "" }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }

        fun of(session: PlaySession): TabListSnapshot {
            val list = session.tabList
            val (entries, header, footer) = list.exclusive {
                Triple(list.uuid.entries.mapNotNull { (uuid, player) -> if (player.listed) Entry(uuid, player) else null }, list.header, list.footer)
            }
            val objective = session.scoreboard.positions[ScoreboardPositions.TAB_LIST]
            val rows = entries.sortedWith(ORDER).take(MAX_ENTRIES).map { entry -> Row(entry, objective?.scores?.get(entry.name)?.let { Score(it.value, it.format) }) }
            val hidden = HudSpec.tabListHidden(SingleplayerSessions.manager(session) != null, rows.size, objective != null)
            return TabListSnapshot(header, footer, objective?.let { Objective(it, it.unit, it.format) }, rows.takeUnless { hidden })
        }
    }
}
