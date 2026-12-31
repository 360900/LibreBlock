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

package org.libreblock.data.scoreboard.team

import org.junit.jupiter.api.Test
import org.libreblock.data.scoreboard.NameTagVisibilities
import org.libreblock.data.scoreboard.TeamCollisionRules
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import kotlin.test.assertEquals
import kotlin.test.assertNotSame

class TeamFormattingTest {
    @Test
    fun `an update replaces every formatting field in one step`() {
        val team = Team("red", TeamFormatting(TextComponent("red"), TextComponent("["), TextComponent("]"), ChatColors.RED.rgb()))
        val before = team.formatting

        team.update(
            TextComponent("Rouge"),
            TextComponent("<"),
            TextComponent(">"),
            ChatColors.BLUE.rgb(),
            friendlyFire = false,
            seeInvisibles = false,
            nameTag = NameTagVisibilities.NEVER,
            collisions = TeamCollisionRules.NEVER,
        )

        val after = team.formatting
        assertNotSame(before, after)
        assertEquals("red", before.name.message)
        assertEquals("[", before.prefix?.message)
        assertEquals("]", before.suffix?.message)
        assertEquals(ChatColors.RED.rgb(), before.color)
        assertEquals("Rouge", after.name.message)
        assertEquals("<", after.prefix?.message)
        assertEquals(">", after.suffix?.message)
        assertEquals(ChatColors.BLUE.rgb(), after.color)
    }
}
