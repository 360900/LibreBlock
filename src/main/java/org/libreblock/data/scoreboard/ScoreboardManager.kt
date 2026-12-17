/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.data.scoreboard

import de.bixilon.kutil.collections.CollectionUtil.lockMapOf
import de.bixilon.kutil.collections.CollectionUtil.synchronizedMapOf
import de.bixilon.kutil.collections.CollectionUtil.synchronizedSetOf
import de.bixilon.kutil.collections.map.LockMap
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.modding.event.events.scoreboard.ScoreTeamChangeEvent
import org.libreblock.protocol.network.session.play.PlaySession

class ScoreboardManager(private val session: PlaySession) {
    val teams: LockMap<String, Team> = lockMapOf()
    val objectives: LockMap<String, ScoreboardObjective> = lockMapOf()
    val holders: MutableSet<String> = synchronizedSetOf()

    val positions: MutableMap<ScoreboardPositions, ScoreboardObjective> = synchronizedMapOf()

    /** Joins come from team packets on the network thread and from spawner entities built on the render thread. */
    private val membership = Any()

    /** A new play phase starts with an empty store (other/gaps-7 statement 1). */
    fun clear() {
        teams.clear()
        objectives.clear()
        holders.clear()
        positions.clear()
    }

    /** [member] leaves its current team, if any, and joins [team] (other/gaps-7 statement 7.4). */
    fun join(team: Team, member: String): Unit = synchronized(membership) {
        getTeam(member)?.let { leave(it, member) }
        team.members += member
        session.tabList.name[member]?.team = team
        updateScoreTeams(team, setOf(member))
    }

    /** False when [member] is not in [team]. */
    fun leave(team: Team, member: String): Boolean = synchronized(membership) {
        if (!team.members.remove(member)) return false
        session.tabList.name[member]?.let { if (it.team === team) it.team = null }
        updateScoreTeams(team, setOf(member), true)
        return true
    }

    fun getTeam(member: String): Team? {
        this.teams.lock.acquire()
        for (team in this.teams.values) {
            if (member !in team.members) {
                continue
            }
            this.teams.lock.release()
            return team
        }
        this.teams.lock.release()
        return null
    }

    fun updateScoreTeams(team: Team, members: Set<String>, remove: Boolean = false, fireEvent: Boolean = true) {
        objectives.lock.acquire()
        for (objective in objectives.values) {
            objective.scores.lock.acquire()
            for ((entity, score) in objective.scores) {
                if (entity !in members) continue
                score.team = if (remove) null else team
                if (!fireEvent) {
                    continue
                }
                session.events.fire(ScoreTeamChangeEvent(session, objective, entity, score, team, remove)) // TODO: fire event after lock is released
            }
            objective.scores.lock.release()
        }
        objectives.lock.release()
    }
}
