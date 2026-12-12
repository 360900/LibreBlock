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

package org.libreblock.terminal.arguments.ui

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.parse
import com.github.ajalt.clikt.parameters.groups.provideDelegate
import org.libreblock.client.ClientOptions
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ClientArgumentTest {

    private class TestCommand : CliktCommand() {
        val client by ClientArgument()
        private var executed = false

        fun test(vararg args: String): TestCommand {
            parse(args.toList())

            if (!executed) throw IllegalStateException("Not executed!")
            return this
        }

        override fun run() {
            client.apply()
            executed = true
        }
    }

    @Test
    fun `show title by default`() {
        ClientOptions.skipTitle = false
        val command = TestCommand().test()
        assertFalse(command.client.noTitle)
        assertFalse(ClientOptions.skipTitle)
    }

    @Test
    fun `skip title`() {
        ClientOptions.skipTitle = false
        val command = TestCommand().test("--no-title")
        assertTrue(command.client.noTitle)
        assertTrue(ClientOptions.skipTitle)
    }

    @Test
    fun `no eros is a deprecated alias`() {
        ClientOptions.skipTitle = false
        val command = TestCommand().test("--no-eros")
        assertFalse(command.client.noTitle)
        assertTrue(ClientOptions.skipTitle)
    }

    /** other/gaps-5 statements 33.1 and 40. */
    @Test
    fun `multiplayer launch flags`() {
        try {
            TestCommand().test()
            assertFalse(ClientOptions.disableMultiplayer)
            assertFalse(ClientOptions.offlineDeveloperMode)
            TestCommand().test("--disableMultiplayer")
            assertTrue(ClientOptions.disableMultiplayer)
            assertFalse(ClientOptions.offlineDeveloperMode)
            ClientOptions.disableMultiplayer = false
            TestCommand().test("--offlineDeveloperMode")
            assertFalse(ClientOptions.disableMultiplayer)
            assertTrue(ClientOptions.offlineDeveloperMode)
        } finally {
            ClientOptions.disableMultiplayer = false
            ClientOptions.offlineDeveloperMode = false
        }
    }
}
