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

package org.libreblock.data.entities.entities.player.additional

import org.libreblock.data.scoreboard.NameTagVisibilities
import org.libreblock.data.scoreboard.TeamCollisionRules
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.data.scoreboard.team.TeamFormatting
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertSame
import org.testng.annotations.Test

@Test(groups = ["scoreboard"])
class PlayerAdditionalTest {

    private fun player(team: Team): PlayerAdditional {
        val scoreboard = createSession().scoreboard
        scoreboard.teams[team.name] = team
        scoreboard.join(team, "Me")
        return PlayerAdditional("Me", scoreboard = scoreboard)
    }

    fun `tab name when custom name set`() {
        val additional = PlayerAdditional("Me")
        val name = TextComponent("hehe")
        additional.displayName = name
        assertSame(additional.tabDisplayName, name) // TODO: verify
    }

    fun `tab name without team`() {
        val additional = PlayerAdditional("Me")
        assertEquals(additional.tabDisplayName, TextComponent("Me"))
    }

    fun `team prefix`() {
        val additional = player(Team("test", TeamFormatting(ChatComponent.EMPTY, prefix = TextComponent("[P]").color(ChatColors.RED))))
        assertEquals(additional.tabDisplayName, BaseComponent(TextComponent("[P]").color(ChatColors.RED), TextComponent("Me")))
    }

    fun `team suffix`() {
        val additional = player(Team("test", TeamFormatting(ChatComponent.EMPTY, suffix = TextComponent("[S]").color(ChatColors.BLUE))))
        assertEquals(additional.tabDisplayName, BaseComponent(TextComponent("Me"), TextComponent("[S]").color(ChatColors.BLUE)))
    }

    fun `team prefix and suffix`() {
        val additional = player(Team("test", TeamFormatting(ChatComponent.EMPTY, prefix = TextComponent("[P]").color(ChatColors.RED), suffix = TextComponent("[S]").color(ChatColors.BLUE))))
        assertEquals(additional.tabDisplayName, BaseComponent(TextComponent("[P]").color(ChatColors.RED), TextComponent("Me"), TextComponent("[S]").color(ChatColors.BLUE)))
    }

    fun `team prefix and suffix and color`() {
        val additional = player(Team("test", TeamFormatting(ChatComponent.EMPTY, color = ChatColors.LIGHT_PURPLE.rgb(), prefix = TextComponent("[P]").color(ChatColors.RED), suffix = TextComponent("[S]").color(ChatColors.BLUE))))
        assertEquals(additional.tabDisplayName, BaseComponent(TextComponent("[P]").color(ChatColors.RED), TextComponent("Me").color(ChatColors.LIGHT_PURPLE), TextComponent("[S]").color(ChatColors.BLUE)))
    }

    fun `team update after joining recolours the whole name`() {
        val team = Team("test", TeamFormatting(ChatComponent.EMPTY, prefix = TextComponent("[P] "), suffix = TextComponent(" *"), color = ChatColors.BLUE.rgb()))
        val additional = player(team)
        team.update(TextComponent("test"), TextComponent("[P] "), TextComponent(" *"), ChatColors.GREEN.rgb(), true, true, NameTagVisibilities.ALWAYS, TeamCollisionRules.ALWAYS)
        assertEquals(additional.tabDisplayName, BaseComponent(TextComponent("[P] ").color(ChatColors.GREEN), TextComponent("Me").color(ChatColors.GREEN), TextComponent(" *").color(ChatColors.GREEN)))
    }

    // TODO: comparing
}
