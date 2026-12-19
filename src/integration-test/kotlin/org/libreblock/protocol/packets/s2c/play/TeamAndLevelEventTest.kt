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

package org.libreblock.protocol.packets.s2c.play

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.scoreboard.NameTagVisibilities
import org.libreblock.data.scoreboard.TeamCollisionRules
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readVector
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readVectorError
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.repeat
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.session
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.text
import org.libreblock.protocol.packets.s2c.play.scoreboard.teams.AddTeamMemberS2CP
import org.libreblock.protocol.packets.s2c.play.scoreboard.teams.CreateTeamS2CP
import org.libreblock.protocol.packets.s2c.play.scoreboard.teams.RemoveTeamS2CP
import org.libreblock.protocol.packets.s2c.play.scoreboard.teams.TeamsS2CF
import org.libreblock.protocol.packets.s2c.play.scoreboard.teams.UnknownTeamActionS2CP
import org.libreblock.protocol.packets.s2c.play.scoreboard.teams.UpdateTeamS2CP
import org.libreblock.protocol.packets.s2c.play.world.WorldEventS2CP
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["protocol"])
class TeamAndLevelEventTest {
    private val session = session()
    private val empty = text("")

    private fun team(hex: String) = readVector(session, hex, { TeamsS2CF.create(it) })

    fun `set player team`() {
        val update = team("70 01 74 02 $empty $empty $empty 00 00 01 0C 00") as UpdateTeamS2CP
        assertEquals(update.nameTagVisibility, NameTagVisibilities.ALWAYS)
        assertEquals(update.collisionRule, TeamCollisionRules.ALWAYS)
        assertEquals(update.color, ChatColors.RED.rgb())

        val names = listOf(NameTagVisibilities.ALWAYS, NameTagVisibilities.NEVER, NameTagVisibilities.HIDE_FOR_ENEMIES, NameTagVisibilities.HIDE_FOR_MATES)
        val rules = listOf(TeamCollisionRules.ALWAYS, TeamCollisionRules.NEVER, TeamCollisionRules.PUSH_ENEMIES, TeamCollisionRules.PUSH_MATES)
        for (id in 0..3) {
            val rule = (3 - id)
            val wire = team("70 01 74 02 $empty $empty $empty 0$id 0$rule 00 00") as UpdateTeamS2CP
            assertEquals(wire.nameTagVisibility, names[id])
            assertEquals(wire.collisionRule, rules[rule])
        }

        val create = team("70 01 74 00 $empty $empty $empty 00 00 00 00 01 01 70") as CreateTeamS2CP
        assertNull(create.color)
        assertEquals(create.members, setOf("p"))

        assertEquals((team("70 01 74 03 01 01 70") as AddTeamMemberS2CP).members, setOf("p"))
        assertTrue(team("70 01 74 01") is RemoveTeamS2CP)
        readVectorError(session, "70 01 74 03 FF FF FF FF 0F", { TeamsS2CF.create(it) })

        assertEquals((team("70 01 74 02 $empty $empty $empty 00 00 01 10 00") as UpdateTeamS2CP).color, ChatColors.BLACK.rgb())
        assertTrue(team("70 01 74 FF") is UnknownTeamActionS2CP)
        assertTrue(team("70 01 74 05") is UnknownTeamActionS2CP)
    }

    fun `level event`() {
        val p = "00 00 00 00 00 00 00 40"
        val global = readVector(session, "30 00 00 03 FF $p 00 00 00 00 01", ::WorldEventS2CP)
        assertEquals(global.eventId, 1023)
        assertTrue(global.isGlobal)
        assertEquals(global.position, BlockPosition(0, 64, 0))

        val sound = WorldEventS2CP.globalSoundPosition(global.position, Vec3d.EMPTY)!!
        assertEquals(sound.length(), 2.0, 1.0E-9)
        assertEquals(WorldEventS2CP.globalSoundPosition(BlockPosition(0, 0, 10), Vec3d.EMPTY), Vec3d(0.09502286762911598, 0.09502286762911598, 1.9954802202114357))

        val notGlobal = readVector(session, "30 00 00 03 FF $p 00 00 00 00 00", ::WorldEventS2CP)
        assertTrue(!notGlobal.isGlobal)

        val dragonEgg = readVector(session, "30 00 00 07 DF $p 00 11 07 12 00", ::WorldEventS2CP)
        assertEquals(WorldEventS2CP.destination(dragonEgg.eventId, dragonEgg.position, dragonEgg.data), BlockPosition(1, 63, 2))
        val enderman = readVector(session, "30 00 00 07 E1 $p 00 7E 7F 7D 00", ::WorldEventS2CP)
        assertEquals(WorldEventS2CP.destination(enderman.eventId, enderman.position, enderman.data), BlockPosition(-1, 64, -2))

        val blockBreak = readVector(session, "30 00 00 07 D1 $p 00 00 00 01 01", ::WorldEventS2CP)
        assertEquals(blockBreak.eventId, 2001)
        assertTrue(blockBreak.isGlobal)
    }
}
