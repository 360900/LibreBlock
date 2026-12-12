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

package org.libreblock.protocol.packets.s2c.play

import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.read
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.session
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.text
import org.libreblock.protocol.packets.s2c.play.scoreboard.objective.ObjectiveS2CF
import org.libreblock.protocol.packets.s2c.play.scoreboard.score.PutScoreboardScoreS2CP
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.annotations.Test

/** Number formats and score display names reach the sidebar (spec ui/hud statement 49). */
@Test(groups = ["protocol"])
class ScoreboardFormatPacketsTest {
    private val session = session()
    private val gold = "0A 08 00 05 63 6F 6C 6F 72 00 04 67 6F 6C 64 00"

    fun `objective and score formats`() {
        read(session, "01 6F 00 ${text("Obj")} 00 01 01 $gold", { ObjectiveS2CF.create(it) }).handle(session)
        val objective = session.scoreboard.objectives["o"]!!

        read(session, "01 70 01 6F 05 01 ${text("Pat")} 01 02 ${text("x")}", ::PutScoreboardScoreS2CP).handle(session)
        val named = objective.scores["p"]!!
        assertEquals(named.display?.message, "Pat")
        assertEquals(HudSpec.scoreText(named.value, named.format, objective.format, HudSpec.SIDEBAR_FORMAT).message, "x")

        read(session, "01 70 01 6F 07 00 00", ::PutScoreboardScoreS2CP).handle(session)
        val plain = objective.scores["p"]!!
        assertNull(plain.display)
        val text = HudSpec.scoreText(plain.value, plain.format, objective.format, HudSpec.SIDEBAR_FORMAT) as TextComponent
        assertEquals(text.message, "7")
        assertEquals(text.color, ChatColors.GOLD)

        read(session, "01 6F 02 ${text("Obj")} 00 00", { ObjectiveS2CF.create(it) }).handle(session)
        assertNull(objective.format)
        assertEquals((HudSpec.scoreText(plain.value, plain.format, objective.format, HudSpec.SIDEBAR_FORMAT) as TextComponent).color, ChatColors.RED)
    }
}
