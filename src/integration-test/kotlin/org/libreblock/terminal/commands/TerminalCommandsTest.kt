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

package org.libreblock.terminal.commands

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.client.Client
import org.libreblock.client.ClientTestUtil.asActive
import org.libreblock.client.JoinPreload
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.config.profile.profiles.account.AccountProfile
import org.libreblock.config.profile.profiles.account.AccountProfileManager
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.data.accounts.types.test.TestAccount
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionPreload
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.versions.VersionLoader
import org.libreblock.protocol.versions.Versions
import org.libreblock.terminal.cli.CLI
import org.libreblock.terminal.commands.session.ActionCommand
import org.libreblock.terminal.commands.session.BenchmarkCommand
import org.libreblock.terminal.commands.session.DebugCommand
import org.libreblock.terminal.commands.session.QueryCommand
import org.libreblock.terminal.commands.session.SayCommand
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.expectThrows
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import org.libreblock.commands.nodes.RootNode
import org.libreblock.commands.stack.CommandStack
import org.libreblock.commands.stack.print.PrintTarget
import org.libreblock.commands.stack.print.StringPrintTarget
import org.libreblock.commands.util.CommandReader
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertNoPacket
import org.libreblock.protocol.network.session.play.PacketTestUtil.test
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.play.item.ItemStackCreateC2SP
import org.libreblock.terminal.commands.rendering.ReloadCommand
import org.libreblock.terminal.commands.session.ItemCommand
import org.libreblock.test.testEntryGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Terminal commands report failures as command errors instead of throwing. */
@Test(groups = ["command"])
class TerminalCommandsTest {

    private fun execute(command: Command, line: String, session: PlaySession? = null): String {
        val print = StringPrintTarget()
        RootNode().addChild(command.node!!).execute(CommandReader(line), CommandStack(session, print))
        return print.toString()
    }

    fun `the descriptions of the help stand in one column`() {
        val lines = mutableListOf<String>()
        val print = object : PrintTarget {
            override fun print(message: Any) {
                lines += message.toString()
            }
        }
        RootNode().addChild(HelpCommand.node).execute(CommandReader("help"), CommandStack(null, print))
        val columns = lines.filter { it.startsWith("  ") }.map { line -> line.indexOf("- ") }
        assertTrue(columns.size > 3)
        assertEquals(columns.toSet().size, 1, "$columns")
    }

    fun `the help of a command is not followed by the overview`() {
        val text = execute(HelpCommand, "help account")
        assertTrue("Account help" in text)
        assertTrue("LibreBlock help" !in text)
    }

    fun `reload without rendering`() {
        for (type in arrayOf("shaders", "textures")) {
            assertTrue("Rendering is not loaded!" in execute(ReloadCommand, "reload $type"))
        }
    }

    fun `item create outside of creative`() {
        val session = createSession()
        session.player.testEntryGamemode(Gamemodes.SURVIVAL)
        assertTrue("Not in creative mode!" in execute(ItemCommand, "item create minecraft:stone", session))
        session.assertNoPacket()
    }

    fun `item create unknown item`() {
        val session = createSession()
        session.player.testEntryGamemode(Gamemodes.CREATIVE)
        assertTrue("Item type not found: minecraft:no_such_item" in execute(ItemCommand, "item create minecraft:no_such_item", session))
        session.assertNoPacket()
    }

    fun `item create in creative`() {
        val session = createSession()
        session.player.testEntryGamemode(Gamemodes.CREATIVE)
        assertEquals(execute(ItemCommand, "item create minecraft:stone", session), "")
        val packet = session.test().take() as ItemStackCreateC2SP
        assertEquals(packet.item!!.item, session.registries.item[minecraft("stone")])
        assertEquals(packet.item!!.count, 64)
    }

    fun `session commands before the join`() {
        val session = createSession()
        session.state = PlaySessionStates.ESTABLISHING
        for ((command, line) in listOf(QueryCommand to "query health", QueryCommand to "query xp", ActionCommand to "action respawn", ItemCommand to "item create minecraft:stone", BenchmarkCommand to "benchmark tnt", DebugCommand to "debug allowFly")) {
            assertEquals(execute(command, line, session).trim().lines().size, 1, line)
            assertTrue("Not in a world yet!" in execute(command, line, session), line)
        }
        session.assertNoPacket()
    }

    fun `ping with an unknown version`() {
        assertTrue("Unknown version 1.no" in execute(PingCommand, "ping localhost 1.no"))
    }

    fun `connect while connected`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val previous: AccountProfile? = AccountProfileManager.selected
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val account = OfflineAccount("Player", null)
            AccountProfileManager.selected = AccountProfile().apply {
                entries[account.id] = account
                selected = account
            }
            val session = createSession()
            client.connect(session, starter = {})
            val end = TimeSource.Monotonic.markNow() + 30.seconds
            while (client.session !== session) {
                check(end.hasNotPassedNow()) { "Not connected" }
                Thread.sleep(10)
            }
            val printed = client.asActive { execute(ConnectCommand, "connect localhost ${VersionLoader.VANILLA}") }
            assertTrue("Already connected to ${session.connection.identifier}. Run disconnect first." in printed, printed)
            assertEquals(printed.trim().lines().size, 1, printed)
            assertSame(client.session, session)
        } finally {
            client.stop()
            if (previous != null) AccountProfileManager.selected = previous
        }
    }

    fun `connect frees what it loaded when the session can not be made`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        val version = Versions[VersionLoader.VANILLA]!!
        val name = version.name
        val created = ArrayList<SessionPreload>()
        client::preload.forceSet(JoinPreload { profiles, loaded ->
            version::name.forceSet(null) // the constructor of the session needs it
            SessionPreload(profiles, loaded, { throw UnsupportedOperationException() }, { AssetsLoader.createIntegrated(profiles.resources, loaded) }, loadLanguage = { _, _ -> throw UnsupportedOperationException() }).start { it() }.also { created += it }
        })
        try {
            client.asActive { expectThrows(NullPointerException::class.java) { ConnectCommand.create("localhost", ServerAddress("127.0.0.1"), TestAccount, ProtocolDefinition.PROTOCOL_VERSION, client.profiles) } }
        } finally {
            version::name.forceSet(name)
        }
        assertNull(created.single().assets())
    }

    /** What a command reports is one line, without a stack trace. */
    fun `the console prints a command error as one line`() {
        val out = ByteArrayOutputStream()
        val previous = System.err
        val previousSession = CLI.session
        CLI.session = createSession().apply { state = PlaySessionStates.ESTABLISHING }
        CLI.commands.addChild(SayCommand.node)
        System.setErr(PrintStream(out))
        try {
            CLI.execute("say hello")
        } finally {
            System.setErr(previous)
            CLI.session = previousSession
        }
        assertEquals(out.toString(), "")
    }
}
