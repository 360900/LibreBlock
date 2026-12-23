/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.packets.s2c.play.scoreboard

import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.scoreboard.NameTagVisibilities
import org.libreblock.data.scoreboard.ScoreboardPositions
import org.libreblock.data.scoreboard.TeamCollisionRules
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.text
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.varInt
import org.libreblock.protocol.packets.s2c.play.scoreboard.objective.CreateObjectiveS2CP.ObjectiveUnits
import org.libreblock.protocol.packets.s2c.play.scoreboard.objective.ObjectiveS2CF
import org.libreblock.protocol.packets.s2c.play.scoreboard.score.PutScoreboardScoreS2CP
import org.libreblock.protocol.packets.s2c.play.scoreboard.score.RemoveScoreboardScoreS2CP
import org.libreblock.protocol.packets.s2c.play.scoreboard.teams.TeamsS2CF
import org.libreblock.protocol.packets.s2c.play.tab.TabListS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.UUID

/** The scoreboard store of other/gaps-7 Part 1. */
@Test(groups = ["protocol"])
class ScoreboardStoreTest {
    private val gold = "0A 08 00 05 63 6F 6C 6F 72 00 04 67 6F 6C 64 00"

    private fun session() = PlayPacketTestUtil.session()
    private fun str(value: String) = varInt(value.length) + " " + value.toByteArray().joinToString(" ") { "%02x".format(it) }
    private fun PlaySession.handle(hex: String, constructor: (PlayInByteBuffer) -> PlayS2CPacket) = PlayPacketTestUtil.read(this, hex, constructor).handle(this)

    private fun PlaySession.addPlayer(uuid: UUID, name: String): PlayerAdditional {
        val id = "%016x%016x".format(uuid.mostSignificantBits, uuid.leastSignificantBits)
        handle("01 01 $id ${str(name)} 00", ::TabListS2CP)
        return tabList.uuid.getValue(uuid)
    }

    private fun PlaySession.objective(name: String, method: Int, display: String = "D", hearts: Boolean = false, format: Boolean = false) {
        val body = if (method == 0 || method == 2) " ${text(display)} ${if (hearts) "01" else "00"} ${if (format) "01 01 $gold" else "00"}" else ""
        handle("${str(name)} ${"%02x".format(method)}$body", { ObjectiveS2CF.create(it) })
    }

    private fun PlaySession.score(holder: String, objective: String, value: Int, display: String? = null, format: Boolean = false) {
        handle("${str(holder)} ${str(objective)} ${varInt(value)} ${if (display != null) "01 ${text(display)}" else "00"} ${if (format) "01 01 $gold" else "00"}", ::PutScoreboardScoreS2CP)
    }

    private fun PlaySession.reset(holder: String, objective: String?) = handle("${str(holder)} ${if (objective != null) "01 ${str(objective)}" else "00"}", ::RemoveScoreboardScoreS2CP)
    private fun PlaySession.display(slot: Int, name: String) = handle("${varInt(slot)} ${str(name)}", ::ObjectivePositionS2CP)
    private fun PlaySession.team(name: String, method: Int, flags: Int = 0x03, players: List<String> = emptyList(), prefix: String = "") {
        val parameters = if (method == 0 || method == 2) " ${text(name)} ${text(prefix)} ${text("")} 00 00 00 ${"%02x".format(flags)}" else ""
        val list = if (method == 0 || method == 3 || method == 4) " ${varInt(players.size)}" + players.joinToString("") { " " + str(it) } else ""
        handle("${str(name)} ${"%02x".format(method)}$parameters$list", { TeamsS2CF.create(it) })
    }

    private fun PlaySession.scores(holder: String) = scoreboard.objectives.values.toList().filter { holder in it.scores }.map { it.name }.toSet()

    fun `add creates an empty objective in no slot`() {
        val session = session()
        session.objective("kills", 0, "Kills")
        val kills = session.scoreboard.objectives["kills"]!!
        assertEquals(kills.displayName?.message, "Kills")
        assertEquals(kills.unit, ObjectiveUnits.INTEGER)
        assertNull(kills.format)
        assertTrue(kills.scores.isEmpty())
        assertTrue(session.scoreboard.positions.isEmpty())
    }

    fun `adding an existing objective is a handling error`() {
        val session = session()
        session.objective("kills", 0)
        assertThrows { session.objective("kills", 0) }
    }

    fun `remove empties its slots and deletes its scores`() {
        val session = session()
        session.objective("kills", 0)
        session.objective("deaths", 0)
        session.display(0, "kills")
        session.display(1, "kills")
        session.score("Al", "kills", 5)
        session.score("Al", "deaths", 2)
        session.objective("kills", 1)
        assertTrue(session.scoreboard.positions.isEmpty())
        assertNull(session.scoreboard.objectives["kills"])
        assertEquals(session.scoreboard.objectives["deaths"]!!.scores["Al"]!!.value, 2)

        session.objective("kills", 0)
        assertTrue(session.scoreboard.objectives["kills"]!!.scores.isEmpty())
        assertTrue(session.scoreboard.positions.isEmpty())
    }

    fun `update replaces display, render type and format and keeps scores`() {
        val session = session()
        session.objective("kills", 0, format = true)
        session.score("Al", "kills", 5)
        session.objective("kills", 2, "K", hearts = true)
        val kills = session.scoreboard.objectives["kills"]!!
        assertEquals(kills.displayName?.message, "K")
        assertEquals(kills.unit, ObjectiveUnits.HEARTS)
        assertNull(kills.format)
        assertEquals(kills.scores["Al"]!!.value, 5)
    }

    fun `unknown objectives and methods are ignored`() {
        val session = session()
        session.objective("kills", 0)
        session.display(1, "kills")
        session.objective("x", 1)
        session.objective("x", 2)
        session.objective("kills", 5)
        session.objective("kills", 0xFF)
        assertEquals(session.scoreboard.objectives.keys, setOf("kills"))
        assertEquals(session.scoreboard.positions[ScoreboardPositions.SIDEBAR]?.name, "kills")
    }

    fun `set score replaces value, display and format`() {
        val session = session()
        session.objective("kills", 0)
        session.score("Al", "kills", 5, "D", true)
        session.score("Al", "kills", 7)
        val score = session.scoreboard.objectives["kills"]!!.scores["Al"]!!
        assertEquals(score.value, 7)
        assertNull(score.display)
        assertNull(score.format)

        session.score("", "kills", 1)
        session.score("#hidden", "kills", 2)
        assertNotNull(session.scoreboard.objectives["kills"]!!.scores[""])
        assertNotNull(session.scoreboard.objectives["kills"]!!.scores["#hidden"])
    }

    fun `removed objectives keep empty holders until reset`() {
        val session = session()
        session.objective("kills", 0); session.objective("deaths", 0)
        session.score("Al", "kills", 5); session.objective("kills", 1)
        assertTrue("Al" in session.scoreboard.holders); assertEquals(session.scores("Al"), emptySet<String>())
        session.reset("Al", "deaths"); assertFalse("Al" in session.scoreboard.holders)
        session.score("Bo", "deaths", 1); session.reset("Bo", null); assertFalse("Bo" in session.scoreboard.holders)
    }

    fun `set score for an unknown objective is ignored`() {
        val session = session()
        session.score("Al", "y", 3)
        assertTrue(session.scoreboard.objectives.isEmpty())
    }

    fun `reset score`() {
        val session = session()
        session.objective("kills", 0)
        session.objective("deaths", 0)
        session.score("Al", "kills", 1)
        session.score("Al", "deaths", 1)
        session.reset("Al", "kills")
        assertEquals(session.scores("Al"), setOf("deaths"))

        session.reset("Al", "deaths")
        assertEquals(session.scores("Al"), emptySet<String>())

        session.score("Al", "kills", 1)
        session.score("Al", "deaths", 1)
        session.reset("Al", null)
        assertEquals(session.scores("Al"), emptySet<String>())

        session.score("Al", "kills", 1)
        session.reset("Al", "zzz")
        session.reset("Al", "")
        assertEquals(session.scores("Al"), setOf("kills"))

        session.objective("kills", 1)
        session.reset("Al", "deaths")
        assertEquals(session.scores("Al"), emptySet<String>())
    }

    fun `display objective`() {
        val session = session()
        session.objective("kills", 0)
        session.objective("", 0)
        session.display(1, "kills")
        session.display(1, "")
        assertNull(session.scoreboard.positions[ScoreboardPositions.SIDEBAR])
        session.display(1, "kills")
        session.display(1, "nope")
        assertNull(session.scoreboard.positions[ScoreboardPositions.SIDEBAR])

        session.display(19, "kills")
        assertEquals(session.scoreboard.positions[ScoreboardPositions.TAB_LIST]?.name, "kills")
        session.display(-1, "")
        assertNull(session.scoreboard.positions[ScoreboardPositions.TAB_LIST])
        session.display(18, "kills")
        assertEquals(session.scoreboard.positions[ScoreboardPositions.TEAM_WHITE]?.name, "kills")
    }

    fun `create moves members from their team`() {
        val session = session()
        val bo = session.addPlayer(UUID(1, 1), "Bo")
        session.team("blue", 0, players = listOf("Bo"))
        assertSame(bo.team, session.scoreboard.teams["blue"])
        session.team("red", 0, flags = 0x02, players = listOf("Al", "Bo"))
        val red = session.scoreboard.teams["red"]!!
        assertFalse(red.friendlyFire)
        assertTrue(red.visibility.invisibleTeam)
        assertEquals(red.members, setOf("Al", "Bo"))
        assertEquals(session.scoreboard.teams["blue"]!!.members, emptySet<String>())
        assertSame(bo.team, red)
    }

    fun `create reuses an existing team`() {
        val session = session()
        session.team("red", 0, players = listOf("Al"))
        val red = session.scoreboard.teams["red"]!!
        session.team("red", 0, flags = 0x00, players = listOf("Cy"), prefix = "P")
        assertSame(session.scoreboard.teams["red"], red)
        assertEquals(red.formatting.prefix?.message, "P")
        assertFalse(red.friendlyFire)
        assertFalse(red.visibility.invisibleTeam)
        assertEquals(red.members, setOf("Al", "Cy"))
    }

    fun `leave of a non member is a handling error after earlier names left`() {
        val session = session()
        session.team("red", 0, players = listOf("Al"))
        assertThrows { session.team("red", 4, players = listOf("Al", "Cy")) }
        assertEquals(session.scoreboard.teams["red"]!!.members, emptySet<String>())

        session.team("red", 3, players = listOf("Al", "Al"))
        assertEquals(session.scoreboard.teams["red"]!!.members, setOf("Al"))
        assertThrows { session.team("red", 4, players = listOf("Al", "Al")) }
    }

    fun `remove clears every membership`() {
        val session = session()
        val al = session.addPlayer(UUID(1, 1), "Al")
        session.objective("kills", 0)
        session.score("Al", "kills", 1)
        session.team("red", 0, players = listOf("Al", "Bo"))
        assertSame(session.scoreboard.objectives["kills"]!!.scores["Al"]!!.team, session.scoreboard.teams["red"])
        session.team("red", 1)
        assertNull(session.scoreboard.teams["red"])
        assertNull(session.scoreboard.getTeam("Al"))
        assertNull(session.scoreboard.getTeam("Bo"))
        assertNull(al.team)
        assertNull(session.scoreboard.objectives["kills"]!!.scores["Al"]!!.team)
    }

    fun `team changes update every player list entry with the name`() {
        val session = session()
        val first = session.addPlayer(UUID(1, 1), "Al")
        val second = session.addPlayer(UUID(2, 2), "Al")
        session.team("red", 0, players = listOf("Al"))
        val red = session.scoreboard.teams["red"]!!
        assertSame(first.team, red)
        assertSame(second.team, red)
        session.team("red", 1)
        assertNull(first.team)
        assertNull(second.team)
    }

    fun `unknown teams are ignored`() {
        val session = session()
        session.team("nope", 2)
        session.team("nope", 3, players = listOf("Al"))
        session.team("nope", 4, players = listOf("Al"))
        session.team("nope", 1)
        session.team("nope", 7)
        assertTrue(session.scoreboard.teams.isEmpty())
    }

    fun `new team defaults`() {
        val session = session()
        session.team("red", 3)
        assertTrue(session.scoreboard.teams.isEmpty())
        val team = Team("red")
        assertEquals(team.formatting.name.message, "red")
        assertNull(team.formatting.color)
        assertTrue(team.friendlyFire)
        assertTrue(team.visibility.invisibleTeam)
        assertEquals(team.visibility.name, NameTagVisibilities.ALWAYS)
        assertEquals(team.collisions, TeamCollisionRules.ALWAYS)
    }
}
