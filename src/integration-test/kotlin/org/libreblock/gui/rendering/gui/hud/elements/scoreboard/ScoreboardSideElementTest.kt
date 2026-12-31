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

package org.libreblock.gui.rendering.gui.hud.elements.scoreboard

import de.bixilon.kutil.unsafe.UnsafeUtil.setUnsafeAccessible
import org.libreblock.data.scoreboard.ScoreboardObjective
import org.libreblock.data.scoreboard.ScoreboardPositions
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertSame
import org.testng.annotations.Test

@Test(groups = ["gui", "hud"])
class ScoreboardSideElementTest {
    private val objective = ScoreboardSideElement::class.java.getDeclaredMethod("objective").apply { setUnsafeAccessible() }

    /** The team-coloured sidebar follows the login-finished profile name, not the account name. */
    fun `team sidebar uses the login profile name`() {
        val session = createSession()
        session.player.additional.name = "Juniper"
        val team = Team("red").apply { formatting = formatting.copy(color = ChatColors.RED.rgb()) }
        session.scoreboard.teams[team.name] = team
        val sidebar = ScoreboardObjective("sidebar")
        val red = ScoreboardObjective("red")
        session.scoreboard.positions[ScoreboardPositions.SIDEBAR] = sidebar
        session.scoreboard.positions[ScoreboardPositions.TEAM_RED] = red
        val element = ScoreboardSideElement(GuiRenderTestUtil.create(session))

        session.scoreboard.join(team, session.account.username)
        assertSame(objective.invoke(element), sidebar)

        session.scoreboard.leave(team, session.account.username)
        session.scoreboard.join(team, "Juniper")
        assertSame(objective.invoke(element), red)
    }
}
