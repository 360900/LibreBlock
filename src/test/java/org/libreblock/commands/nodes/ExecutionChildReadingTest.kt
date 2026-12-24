/*
 * LibreBlock
 * Copyright (C) 2020-2022 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.commands.nodes

import org.libreblock.commands.errors.DeadEndError
import org.libreblock.commands.errors.literal.ExpectedLiteralArgument
import org.libreblock.commands.errors.literal.InvalidLiteralArgumentError
import org.libreblock.commands.errors.literal.TrailingTextError
import org.libreblock.commands.errors.reader.ExpectedWhitespaceError
import org.libreblock.commands.parser.brigadier.string.StringParseError
import org.libreblock.commands.parser.brigadier.string.StringParser
import org.libreblock.commands.stack.CommandStack
import org.libreblock.commands.util.CommandReader
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue


internal class ExecutionChildReadingTest {

    private fun createCommand(): CommandNode {
        return RootNode()
            .addChild(LiteralNode("0_literal"))
            .addChild(
                LiteralNode("1_literal")
                    .addChild(LiteralNode("1_literal_2"))
                    .addChild(LiteralNode("2_literal_2", executable = true))
            )
            .addChild(LiteralNode("2_literal", executable = true))
            .addChild(
                LiteralNode("1_execute")
                    .addChild(ArgumentNode("args", StringParser(StringParser.StringModes.GREEDY), executable = true))
            )
    }

    @Test
    fun `a sub command does not run its parent too`() {
        val ran = mutableListOf<String>()
        val root = RootNode().addChild(
            LiteralNode("help", executor = { ran += "help" })
                .addChild(LiteralNode("account", executor = { ran += "account" }))
                .addChild(ArgumentNode("topic", StringParser(StringParser.StringModes.GREEDY), executable = true))
        )
        root.execute(CommandReader("help account"), CommandStack())
        assertEquals(listOf("account"), ran)
        root.execute(CommandReader("help topic"), CommandStack())
        assertEquals(listOf("account", "help"), ran)
    }

    @Test
    fun testCreation() {
        assertTrue(createCommand() is RootNode)
    }

    @Test
    fun testValid() {
        val stack = CommandStack()
        assertDoesNotThrow { (createCommand().execute(CommandReader("1_execute test"), stack)) }
        assertNotNull(stack["1_execute"])
        assertEquals(stack["args"], "test")
    }

    @Test
    fun testValid2() {
        val stack = CommandStack()
        assertDoesNotThrow { (createCommand().execute(CommandReader("1_execute this is a really long valid greedy read string..."), stack)) }
        assertNotNull(stack["1_execute"])
        assertEquals(stack["args"], "this is a really long valid greedy read string...")
    }

    @Test
    fun testInvalidLiteralValid() {
        assertThrows<InvalidLiteralArgumentError> { (createCommand().execute(CommandReader("3_404_not_found"), CommandStack())) }
    }

    @Test
    fun testBlankStringArgument() {
        assertThrows<StringParseError> { (createCommand().execute(CommandReader("1_execute "), CommandStack())) }
    }

    @Test
    fun testNoStringArgument() {
        assertThrows<ExpectedWhitespaceError> { (createCommand().execute(CommandReader("1_execute"), CommandStack())) }
    }

    @Test
    fun testDeadEnd() {
        assertThrows<DeadEndError> { (createCommand().execute(CommandReader("0_literal"), CommandStack())) }
    }

    @Test
    fun testTrailingData() {
        assertThrows<TrailingTextError> { (createCommand().execute(CommandReader("0_literal test"), CommandStack())) }
    }

    @Test
    fun testEmpty() {
        assertThrows<ExpectedLiteralArgument> { (createCommand().execute(CommandReader(""), CommandStack())) }
    }

    @Test
    fun testTrailingWhitespace() {
        assertDoesNotThrow { createCommand().execute(CommandReader("2_literal "), CommandStack()) }
    }

    @Test
    fun test2TrailingWhitespace() {
        assertDoesNotThrow { createCommand().execute(CommandReader("1_literal 2_literal_2 "), CommandStack()) }
    }

    @Test
    fun testEmptyRootNode() {
        assertThrows<DeadEndError> { RootNode().execute(CommandReader(""), CommandStack()) }
    }

    @Test
    fun testTrailingTextEmptyRootNode() {
        assertThrows<TrailingTextError> { RootNode().execute(CommandReader("trailing"), CommandStack()) }
    }
}
