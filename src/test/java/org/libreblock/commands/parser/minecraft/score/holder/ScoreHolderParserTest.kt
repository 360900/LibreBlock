/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.commands.parser.minecraft.score.holder

import org.libreblock.commands.parser.minecraft.target.TargetSelectors
import org.libreblock.commands.parser.minecraft.target.targets.selector.SelectorEntityTarget
import org.libreblock.commands.util.CommandReader
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

internal class ScoreHolderParserTest {

    @Test
    fun `read name`() {
        assertEquals(ScoreHolder.Named("Bixilon"), ScoreHolderParser().parse(CommandReader("Bixilon")))
    }

    @Test
    fun `read quoted name`() {
        assertEquals(ScoreHolder.Named("Player Name"), ScoreHolderParser().parse(CommandReader("\"Player Name\"")))
    }

    @Test
    fun `read single selector`() {
        val parsed = ScoreHolderParser().parse(CommandReader("@s"))
        assertIs<ScoreHolder.Selected>(parsed)
        assertEquals(TargetSelectors.SELF, (parsed.target as SelectorEntityTarget).selector)
    }

    @Test
    fun `read selector with limit`() {
        val parsed = ScoreHolderParser().parse(CommandReader("@e[limit=1]"))
        assertIs<ScoreHolder.Selected>(parsed)
    }

    @Test
    fun `reject multiple selector`() {
        assertThrows<ScoreHolderParseError> { ScoreHolderParser().parse(CommandReader("@a")) }
    }

    @Test
    fun `read multiple selector when allowed`() {
        val parsed = ScoreHolderParser(allowMultiple = true).parse(CommandReader("@a"))
        assertIs<ScoreHolder.Selected>(parsed)
        assertEquals(TargetSelectors.ALL_PLAYERS, (parsed.target as SelectorEntityTarget).selector)
    }

    @Test
    fun `read wildcard when allowed`() {
        assertEquals(ScoreHolder.All, ScoreHolderParser(allowMultiple = true).parse(CommandReader("*")))
    }

    @Test
    fun `reject wildcard when not allowed`() {
        assertThrows<ScoreHolderParseError> { ScoreHolderParser().parse(CommandReader("*")) }
    }

    @Test
    fun `read empty`() {
        assertThrows<ScoreHolderParseError> { ScoreHolderParser().parse(CommandReader("")) }
    }

    @Test
    fun `suggest does not throw`() {
        assertTrue(ScoreHolderParser().getSuggestions(CommandReader("@")).isEmpty())
    }
}
