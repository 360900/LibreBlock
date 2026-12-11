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

package org.libreblock.commands

import org.junit.jupiter.api.Test
import org.libreblock.commands.CommandCheck.Results
import org.libreblock.commands.nodes.ArgumentNode
import org.libreblock.commands.nodes.LiteralNode
import org.libreblock.commands.nodes.SessionNode
import org.libreblock.commands.parser.minecraft.message.MessageParser
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** run_command checks of spec ui/chat statements 26 and 36. */
class CommandCheckTest {

    private fun tree(): SessionNode {
        val root = SessionNode()
        root.addChild(LiteralNode("say").addChild(ArgumentNode("message", MessageParser, executable = true)))
        root.addChild(LiteralNode("gamemode").addChild(LiteralNode("creative", executable = true)).apply { restricted = true })
        root.addChild(LiteralNode("time").addChild(LiteralNode("query", executable = true)))
        root.addChild(LiteralNode("execute").addChild(LiteralNode("run", redirect = root)))
        return root
    }

    @Test
    fun `message argument requires a signature`() {
        assertEquals(Results.SIGNATURE_REQUIRED, CommandCheck.check(tree(), "say hi"))
    }

    @Test
    fun `unknown and incomplete commands are parse errors`() {
        assertEquals(Results.PARSE_ERRORS, CommandCheck.check(tree(), "unknown"))
        assertEquals(Results.PARSE_ERRORS, CommandCheck.check(tree(), "time"))
        assertEquals(Results.PARSE_ERRORS, CommandCheck.check(tree(), "time query extra"))
        assertEquals(Results.PARSE_ERRORS, CommandCheck.check(null, "time query"))
    }

    @Test
    fun `restricted nodes need permissions`() {
        assertEquals(Results.PERMISSIONS_REQUIRED, CommandCheck.check(tree(), "gamemode creative"))
        assertEquals(Results.NO_ISSUES, CommandCheck.check(tree(), "time query"))
    }

    @Test
    fun `root redirects do not require signatures`() {
        assertEquals(Results.NO_ISSUES, CommandCheck.check(tree(), "execute run say hi"))
        assertTrue(CommandCheck.needsMessages(tree(), "execute run say hi"))
        assertTrue(CommandCheck.needsMessages(tree(), "say hi"))
        assertFalse(CommandCheck.needsMessages(tree(), "time query"))
    }
}
