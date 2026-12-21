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
import org.libreblock.commands.arguments.CommandBoxController
import org.libreblock.commands.arguments.CommandBoxSettings
import org.libreblock.commands.arguments.CommandDispatcher
import org.libreblock.commands.arguments.CommandNode26
import org.libreblock.commands.arguments.CommandParseContext
import org.libreblock.commands.arguments.EntityArgumentType
import org.libreblock.commands.arguments.InlineOrReferenceArgumentType
import org.libreblock.commands.arguments.MessageArgumentType
import org.libreblock.commands.arguments.SuggestionCollector
import org.libreblock.commands.arguments.SuggestionResult
import org.libreblock.data.text.TextComponent
import org.libreblock.data.registries.identified.Namespaces.minecraft
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** run_command checks of spec ui/chat statements 26 and 36 against the 26.4 tree (command/arguments rules 5, 6, 11 to 13). */
class CommandCheckTest {
    private val level0 = CommandParseContext.normal(playerPermissionLevel = { 0 })
    private val level2 = CommandParseContext.normal(playerPermissionLevel = { 2 })

    private fun tree(): CommandDispatcher {
        val root = CommandNode26.Root()
        root.addChild(CommandNode26.Literal("say").addChild(CommandNode26.Argument("message", MessageArgumentType, executable = true)))
        root.addChild(CommandNode26.Literal("gamemode", restricted = true).addChild(CommandNode26.Literal("creative", executable = true)))
        root.addChild(CommandNode26.Literal("time").addChild(CommandNode26.Literal("query", executable = true)))
        root.addChild(CommandNode26.Literal("execute").addChild(CommandNode26.Literal("run", redirect = root)))
        root.addChild(CommandNode26.Literal("tp").addChild(CommandNode26.Argument("target", EntityArgumentType(single = true, playersOnly = false), executable = true)))
        root.addChild(CommandNode26.Literal("dialog").addChild(CommandNode26.Literal("show").addChild(CommandNode26.Argument("targets", EntityArgumentType(single = false, playersOnly = true))
            .addChild(CommandNode26.Argument("dialog", InlineOrReferenceArgumentType(minecraft("dialog")), executable = true)))))
        return CommandDispatcher(root)
    }

    private fun check(command: String, context: CommandParseContext = level0) = CommandCheck.check(tree(), command, context)

    @Test
    fun `message argument requires a signature`() {
        assertEquals(Results.SIGNATURE_REQUIRED, check("say hi"))
    }

    @Test
    fun `unknown and incomplete commands are parse errors`() {
        assertEquals(Results.PARSE_ERRORS, check("unknown"))
        assertEquals(Results.PARSE_ERRORS, check("time"))
        assertEquals(Results.PARSE_ERRORS, check("time query extra"))
        assertEquals(Results.PARSE_ERRORS, CommandCheck.check(CommandDispatcher(), "time query", level0))
    }

    @Test
    fun `restricted nodes need permissions`() {
        assertEquals(Results.PERMISSIONS_REQUIRED, check("gamemode creative"))
        assertEquals(Results.NO_ISSUES, check("time query"))
    }

    @Test
    fun `selectors need the gamemaster level`() {
        assertEquals(Results.PARSE_ERRORS, check("tp @p"))
        assertEquals(Results.PERMISSIONS_REQUIRED, check("tp @p", level2))
        assertEquals(Results.NO_ISSUES, check("tp Steve"))
    }

    @Test
    fun `inline dialogs parse as SNBT`() {
        assertEquals(Results.PERMISSIONS_REQUIRED, check("""dialog show @s {type:"minecraft:notice",title:"Hi"}""", level2))
        assertEquals(Results.NO_ISSUES, check("dialog show Steve minecraft:server_links"))
        assertEquals(Results.PARSE_ERRORS, check("""dialog show Steve {type:"minecraft:notice"} x"""))
    }

    @Test
    fun `selector tooltips are translated`() {
        val context = CommandParseContext.normal(playerPermissionLevel = { 2 }, translate = { key -> TextComponent("T:$key") })
        val result = EntityArgumentType(single = false, playersOnly = false).listSuggestions(context, SuggestionCollector("@", 0)) as SuggestionResult.Local
        assertEquals("T:argument.entity.selector.allEntities", result.items.first { it.text == "@e" }.tooltip?.message)
    }

    @Test
    fun `root redirects do not require signatures`() {
        val dispatcher = tree()
        val box = CommandBoxController(CommandBoxSettings.CHAT_SCREEN, { dispatcher }, { level0 })
        assertEquals(Results.NO_ISSUES, check("execute run say hi"))
        assertTrue(box.needsMessages("/execute run say hi"))
        assertTrue(box.needsMessages("/say hi"))
        assertFalse(box.needsMessages("/time query"))
    }
}
