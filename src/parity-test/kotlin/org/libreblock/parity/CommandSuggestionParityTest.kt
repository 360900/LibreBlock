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

package org.libreblock.parity

import java.util.concurrent.TimeUnit
import org.libreblock.commands.arguments.CommandSyntaxError
import org.libreblock.commands.arguments.SuggestionResult
import org.libreblock.parity.ParityUtil.await
import org.libreblock.protocol.versions.VersionLoader
import org.libreblock.util.nbt.Snbt
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.AfterClass
import org.testng.annotations.BeforeClass
import org.testng.annotations.DataProvider
import org.testng.annotations.Test

/** The client completes a command itself with the same texts, range and order as the server's reply for that input. */
class CommandSuggestionParityTest {
    private lateinit var server: VanillaServer
    private lateinit var client: ParityClient

    @BeforeClass
    fun setup() {
        server = VanillaServer(ParityUtil.release(VersionLoader.VANILLA))
        client = ParityClient(server)
        for (team in listOf("beta", "Alpha", "Gamma", "delta")) server.command("team add $team")
        server.command("op Parity")
        await(TIMEOUT, { "No operator commands" }) { client.session.commandDispatcher.root.children.any { it.usageText == "give" } }
    }

    @AfterClass(alwaysRun = true)
    fun teardown() {
        if (::client.isInitialized) client.close()
        if (::server.isInitialized) server.close()
    }

    @DataProvider
    fun inputs() = arrayOf(
        "/", "/ga", "/gamemode ", "/give @s ston", "/give @s minecraft:oak_", "/setblock ~ ~ ~ oak_stairs[", "/setblock ~ ~ ~ oak_stairs[facing=", "/setblock ~ ~ ~ oak_stairs[facing=east",
        "/setblock ~ ~ ~ oak_stairs[facing=east,", "/setblock ~ ~ ~ ston", "/setblock ~ ~ ~ stone ", "/give @s stone", "/give @s stone[", "/give @s stone[!", "/give @s stone[damage", "/give @s stone[damage=1", "/give @s stone[damage=1,",
        "/kill ", "/kill @", "/kill @e[", "/kill @e[l", "/kill @e[limit=1", "/kill @e[limit=1,", "/kill @e[sort=", "/kill @e[type=", "/kill @e[type=!", "/kill @e[type=pig]", "/kill @e[gamemode=", "/kill @e[team=",
        "/effect give @s ", "/execute ", "/execute as @s ", "/execute anchored ", "/execute align ", "/scoreboard objectives setdisplay ", "/team join ", "/team modify beta color ", "/summon ", "/summon pi",
        "/tp ", "/tp @s ", "/tp @s ~", "/tp @s ~ ~ ~ ", "/tp @s ~ ~ ~ facing entity ", "/teleport @s ", "/data get entity ", "/fill ~ ~ ~ ", "/particle ", "/particle flame ",
        "/tellraw @s {", "/tellraw @s t", "/data merge entity @s ", "/data merge entity @s {", "/data merge entity @s {a:", "/data merge entity @s {a:1",
        "/summon pig ~ ~ ~ {", "/give @s stone[damage=1,!", "/give @s stone[!damage,", "/give @s stone[!damage", "/give @s stone[damage=1b", "/clear @s stone[",
        "/clear @s stone[damage", "/clear @s ", "/clear @s #", "/clear @s  ", "/clear @s # ", "/clear @s # lo", "/clear @s # logs", "/kill @e[ ", "/kill @e[ l", "/execute if block ~ ~ ~ ", "/execute if block ~ ~ ~ #minecraft:stairs[", "/data modify entity @s x set value t",
        "/data modify entity @s x set value tr", "/data modify entity @s x set value 1", "/data modify entity @s x set value 1b", "/data modify entity @s x set value 1.5", "/data modify entity @s x set value {", "/data modify entity @s x set value {a",
        "/data modify entity @s x set value {a:1", "/data modify entity @s x set value {a:1}", "/data modify entity @s x set value {a:1,", "/data modify entity @s x set value {a:t", "/data modify entity @s x set value [1", "/data modify entity @s x set value [1b",
        "/data modify entity @s x set value [B;", "/data modify entity @s x set value [B;1b", "/data modify entity @s x set value bool(1", "/data modify entity @s x set value \"a\"", "/data modify entity @s x set value \"a",
        "/data modify entity @s x set value {\"a\"",
        "/data modify entity @s x set value \"", "/data modify entity @s x set value -", "/data modify entity @s x set value {a:-", "/data modify entity @s x set value [I;1,", "/data modify entity @s x set value true", "/data modify entity @s x set value 0", "/data modify entity @s x set value 0x", "/data modify entity @s x set value \"\\", "/data modify entity @s x set value 1e",
        "/tellraw @s ", "/tellraw @s {text:", "/give @s stone[damage=", "/data modify entity @s x set value ", "/data modify entity @s x set value {a:", "/data modify entity @s x set value [", "/data modify entity @s x set value [1b,",
        "/data modify entity @s x set value bool(", "/data modify entity @s x set value bool(true,", "/data modify entity @s x set value 1_", "/data modify entity @s x set value +", "/data modify entity @s x set value 0b", "/data modify entity @s x set value 01", "/data modify entity @s x set value tr ",
        "/data modify entity @s x set value t", "/data modify entity @s x set value true", "/data modify entity @s x set value true ", "/data modify entity @s x set value 1abc", "/data modify entity @s x set value 99999999999", "/data modify entity @s x set value 300b",
        "/data modify entity @s x set value 1s", "/data modify entity @s x set value 1u", "/data modify entity @s x set value 1S", "/data modify entity @s x set value 1sb", "/data modify entity @s x set value 1i", "/data modify entity @s x set value 1f",
        "/data modify entity @s x set value 1.", "/data modify entity @s x set value 0x1", "/data modify entity @s x set value 0b1", "/data modify entity @s x set value 0x1b", "/data modify entity @s x set value bool(1)", "/data modify entity @s x set value bool(1,",
        "/data modify entity @s x set value {a:1b", "/data modify entity @s x set value {a:1s", "/data modify entity @s x set value {a:1u", "/data modify entity @s x set value {a:01", "/data modify entity @s x set value {a:300b", "/data modify entity @s x set value {a:true",
        "/data modify entity @s x set value [1,", "/data modify entity @s x set value [B", "/data modify entity @s x set value [B;-", "/data modify entity @s x set value [B;1", "/data modify entity @s x set value [B;0", "/data modify entity @s x set value [B;1s",
        "/data modify entity @s x set value [B;300b", "/data modify entity @s x set value [B;1,", "/data modify entity @s x set value \"\\N", "/data modify entity @s x set value \"\\N{", "/data modify entity @s x set value \"\\N{SPACE", "/data modify entity @s x set value \"\\x4",
        "/setblock ~ ~ ~ oak_log", "/setblock ~ ~ ~ chest", "/setblock ~ ~ ~ oak_log[ ", "/setblock ~ ~ ~ oak_log[a", "/setblock ~ ~ ~ oak_log[axis", "/setblock ~ ~ ~ oak_log[axis=q",
        "/setblock ~ ~ ~ oak_log[axis=z", "/setblock ~ ~ ~ redstone_wire[power=1", "/setblock ~ ~ ~ chest[facing=north,", "/setblock ~ ~ ~ chest[facing=north,facing", "/setblock ~ ~ ~ chest[facing=north]", "/setblock ~ ~ ~ chest[facing=north]{",
        "/setblock ~ ~ ~ oak_log[axis=x q", "/execute if block ~ ~ ~ #minecraft:lo", "/execute if block ~ ~ ~ #logs", "/execute if block ~ ~ ~ #logs[axis", "/execute if block ~ ~ ~ #logs[axis=", "/execute if block ~ ~ ~ #logs[axis=x",
        "/execute if block ~ ~ ~ #logs[axis=x ", "/execute if block ~ ~ ~ #logs[axis=x q", "/execute if block ~ ~ ~ #logs[axis=q", "/execute if block ~ ~ ~ #logs[axis=x,", "/execute if block ~ ~ ~ #stairs[facing=east", "/execute if block ~ ~ ~ #stairs[facing=east,",
        "/execute if block ~ ~ ~ #shulker_boxes[", "/execute if block ~ ~ ~ #shulker_boxes", "/execute if block ~ ~ ~ #all_signs[waterlogged=true", "/give @s stone[dam", "/give @s stone[damage=1 ", "/give @s stone[max_stack_size=100",
        "/give @s stone[damage=1,damage", "/give @s stone[!damage,damage", "/give @s stone[damage=1,!damage", "/give @s stone[damage=1]", "/give @s stone[ ", "/give @s stone[damage=1, ", "/give @s stone[ damage", "/give @s stone[damage ", "/give @s stone[damage =", "/give @s stone[damage= ", "/give @s stone[! ", "/give @s stone[! damage", "/give @s stone[!damage ", "/give @s stone[damage=1 , ", "/give @s stone[damage=1, dam", "/give @s stone[damage=1,dam",
        "/clear @s *", "/clear @s stone[!", "/clear @s stone[damage=", "/clear @s stone[damage=1", "/clear @s stone[damage=1,", "/clear @s stone[damage=1|",
        "/clear @s stone[map_post_processing", "/clear @s stone[damage=1]", "/clear @s stone[count", "/clear @s stone[dam", "/clear @s stone[enchantments", "/clear @s stone[count=1",
        "/gamerule respawn", "/gamerule spawn", "/gamerule RESP", "/weather r", "/tim", "/setblock ~ ~ ~ oak_log[\"", "/setblock ~ ~ ~ oak_log[\"ax", "/setblock ~ ~ ~ oak_log[\"axis\"=\"y",
        "/execute if block ~ ~ ~ #logs[\"ax", "/execute if block ~ ~ ~ #logs[\"axis\"=\"y", "/kill @e[\"", "/kill @e[\"li", "/give @s stone[]", "/clear @s stone[]", "/clear @s *[lore~{a:1}", "/clear @s *[lore~{a:1}]",
    ).map { arrayOf(it) }.toTypedArray()

    @Test(dataProvider = "inputs")
    fun completionsEqualServer(input: String) {
        val session = client.session
        val remote = session.serverSuggestions.request(input).get(TIMEOUT, TimeUnit.MILLISECONDS)
        val context = session.createCommandContext()
        val dispatcher = session.commandDispatcher
        val result = dispatcher.getCompletionSuggestions(dispatcher.parse(input, context, 1), input.length, context)
        assertFalse(result.askServer, "Client asks the server")
        assertEquals(describe(result.local), describe(remote))
    }

    @DataProvider
    fun wrong() = arrayOf(
        "give @s stone[ ]", "give @s stone[!", "give @s stone[", "give @s stone[damage=1,", "clear @s nope", "clear @s #nope", "clear @s *[", "clear @s *[foo ~1]", "clear @s stone[damage=a]",
        "dialog show @s nope", "execute if block ~ ~ ~ #nope", "data modify entity @s x set value bool(", "data modify entity @s x set value bool(\"x\"", "data modify entity @s x set value bool(1", "data modify entity @s x set value foo(1",
        "data modify entity @s x set value \"\\q\"", "data modify entity @s x set value .5e999d x", "data modify entity @s x set value 2147483648e999d x",
        "gam", "gamerule respawn", "weather rai", "setblock ~ ~ ~ oak_log[\"ax", "setblock ~ ~ ~ oak_log[\"axis\"=\"y", "execute if block ~ ~ ~ #logs[\"ax", "kill @e[\"li", "give @s stone[!]", "give @s stone[]x", "clear @s *[minecraft:]",
        "clear @s *[lore~1]", "clear @s *[lore~1b]", "clear @s *[lore~\"a\"]", "clear @s *[lore~[1,b]]", "clear @s *[lore~{a:1}", "clear @s *[foo~{}]", "clear @s *[foo~{a:1}]", "clear @s *[creative_slot_lock]", "clear @s *[creative_slot_lock~1]",
        "data modify entity @s x set value bool(1 x", "data modify entity @s x set value bool(1,2", "data modify entity @s x set value {a:bool(1", "data modify entity @s x set value bool(\"x\")", "data modify entity @s x set value uuid(\"x\"",
        "data modify entity @s x set value uuid(\"0-0-0-0-1\"", "data modify entity @s x set value foo(", "data modify entity @s x set value \"a", "data modify entity @s x set value '\\x4", "data modify entity @s x set value 1e999 x",
    ).map { arrayOf(it) }.toTypedArray()

    /** No entity runs the command, so only reading it can fail. */
    @Test(dataProvider = "wrong")
    fun errorsEqualServer(command: String) {
        val input = "execute as @e[tag=none] run $command"
        val session = client.session
        val parse = session.commandDispatcher.parse(input, session.createCommandContext(), 0)
        val error = parse.exceptions.values.singleOrNull() ?: CommandSyntaxError.at(parse.reader, if (parse.context.isRangeEmpty) "command.unknown.command" else "command.unknown.argument")
        // the answer is the message and CONTEXT characters before the position, then the rest
        val answer = server.command(input)
        assertTrue(answer.endsWith(MARKER), "No error of the server: $answer")
        val position = error.position
        assertEquals("${serverText(error)}...${input.substring(position - CONTEXT)}$MARKER", answer.filter { it != '\n' })
    }

    /** LibreBlock words its errors itself, so the server puts the key and the arguments into text: as a team's prefix, which its answer repeats. */
    private fun serverText(error: CommandSyntaxError): String {
        fun prefix(text: Any) = server.command("team modify beta prefix ${Snbt.write(text)}")
        val (before, after) = prefix("@@").split("@@")
        val text = error.customMessage?.message ?: mapOf("translate" to error.key, "with" to error.args.map { it.toString() })
        val answer = prefix(text)
        assertTrue(answer.startsWith(before) && answer.endsWith(after), answer)
        return answer.removePrefix(before).removeSuffix(after)
    }

    @DataProvider
    fun right() = arrayOf(
        "give @s stone[]", "clear @s stone[]", "clear @s *[]", "clear @s *[lore~{}]", "clear @s *[lore~{a:1}]", "clear @s *[!lore~{a:{b:[1]}}]", "clear @s *[creative_slot_lock~{a:1}]",
        "data modify entity @s x set value bool(1)", "data modify entity @s x set value bool (1,)", "data modify entity @s x set value \"\\n\\N{Space}\"",
    ).map { arrayOf(it) }.toTypedArray()

    @Test(dataProvider = "right")
    fun acceptedLikeServer(command: String) {
        val session = client.session
        val parse = session.commandDispatcher.parse(command, session.createCommandContext(), 0)
        val answer = server.command(command)
        assertTrue(answer.isNotBlank(), "The server did not reply")
        assertFalse(MARKER in answer, answer)
        assertTrue(parse.exceptions.isEmpty() && !parse.reader.canRead(), "The client refuses it: ${parse.exceptions.values}")
    }

    @DataProvider
    fun usages() = arrayOf("clone", "gamemode", "time", "weather clear", "team add", "title @s times").map { arrayOf(it) }.toTypedArray()

    /** The usage lines of the chat box are those of the help command. */
    @Test(dataProvider = "usages")
    fun usageEqualsHelp(command: String) {
        val session = client.session
        val dispatcher = session.commandDispatcher
        val context = session.createCommandContext()
        val input = "$command "
        val node = dispatcher.findSuggestionContext(dispatcher.parse(input, context, 0).context, input.length).parent
        val lines = dispatcher.getSmartUsage(node, context).values.joinToString("") { "/$command $it" }
        assertEquals(lines, server.command("help $command").filter { it != '\n' })
    }

    private fun describe(result: SuggestionResult.Local) = result.items.take(SERVER_LIMIT).let { items -> if (items.isEmpty()) "nothing" else "${items.first().start}..${items.first().end} ${items.map { it.text }}" }

    private companion object {
        const val TIMEOUT = 10_000L
        const val CONTEXT = CommandSyntaxError.CONTEXT_AMOUNT
        const val MARKER = "<--[HERE]"
        const val SERVER_LIMIT = 1000 // entries in one reply
    }
}
