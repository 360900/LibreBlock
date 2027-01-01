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

package org.libreblock.terminal.arguments.connect

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.core.parse
import com.github.ajalt.clikt.parameters.groups.provideDelegate
import org.junit.jupiter.api.Test
import org.libreblock.client.DisconnectMessages
import org.libreblock.data.language.OwnText
import org.libreblock.singleplayer.SingleplayerException
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SingleplayerArgumentTest {
    @Test
    fun `parses a world id`() {
        val command = TestCommand()
        val id = UUID.randomUUID().toString()

        command.parse(arrayOf("--singleplayer", id))

        assertEquals(id, command.singleplayer.world)
        assertNotNull(command.singleplayer.factory)
    }

    @Test
    fun `is absent without the option`() {
        val command = TestCommand()

        command.parse(emptyArray())

        assertNull(command.singleplayer.world)
        assertNull(command.singleplayer.factory)
    }

    @Test
    fun `something else than a world id is a usage error`() {
        val error = assertFailsWith<UsageError> { TestCommand().parse(arrayOf("--singleplayer", "nope")) }
        assertTrue("nope" in error.message!!, error.message)
    }

    @Test
    fun `a missing world is one line in the log`() {
        assertEquals("No singleplayer world", DisconnectMessages.joinFailed(SingleplayerException(OwnText.plain("No singleplayer world"))))
    }

    private class TestCommand : CliktCommand("test") {
        val singleplayer by SingleplayerArgument()

        override fun run() {}
    }
}
