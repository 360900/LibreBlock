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

package org.libreblock.commands.arguments

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

class CommandTreeAndChatTest {

    @Test
    fun `split-point, identifier, and prefixed tag matching vectors`() {
        val stone = minecraft("stone")
        val cobble = minecraft("cobblestone")
        val bricks = minecraft("stone_bricks")

        assertTrue(SuggestionMatcher.matchesIdentifier(stone, "stone"))
        assertFalse(SuggestionMatcher.matchesIdentifier(cobble, "stone"))
        assertTrue(SuggestionMatcher.matchesIdentifier(bricks, "stone"))
        assertTrue(SuggestionMatcher.matchesIdentifier(bricks, "bricks"))
        assertTrue(SuggestionMatcher.matchesIdentifier(stone, "minecraft:st"))
        assertFalse(SuggestionMatcher.matchesIdentifier(stone, "craft"))

        val logs = listOf(minecraft("logs"))
        val matched = mutableListOf<String>()
        SuggestionMatcher.filterPrefixedIdentifiers(logs, "#log", "#") { _, text -> matched += text }
        assertEquals(listOf("#minecraft:logs"), matched)

        val unmatched = mutableListOf<String>()
        SuggestionMatcher.filterPrefixedIdentifiers(logs, "log", "#") { _, text -> unmatched += text }
        assertTrue(unmatched.isEmpty())

        val emptyMatched = mutableListOf<String>()
        SuggestionMatcher.filterPrefixedIdentifiers(logs, "", "#") { _, text -> emptyMatched += text }
        assertEquals(listOf("#minecraft:logs"), emptyMatched)
    }

    @Test
    fun `completions of one node are sorted without case`() {
        val root = CommandNode26.Root()
        val gamemode = CommandNode26.Literal("mode")
        gamemode.addChild(CommandNode26.Argument("mode", WordArgumentType, customSuggestion = CustomSuggestionSpec.Literal(listOf("survival", "creative", "Zeta", "adventure", "@s", "~", "b", "B"))))
        root.addChild(gamemode)
        val dispatcher = CommandDispatcher(root)
        val context = CommandParseContext.normal(playerPermissionLevel = { 0 })
        val result = dispatcher.getCompletionSuggestions(dispatcher.parse("mode ", context), 5, context)
        assertEquals(listOf("@s", "adventure", "b", "B", "creative", "survival", "Zeta", "~"), result.local.items.map { it.text })
    }

    @Test
    fun `server suggestion request lifecycle vectors`() {
        val sent = mutableListOf<Pair<Int, String>>()
        val manager = ServerSuggestionManager { id, input -> sent += id to input }

        val f0 = manager.request("/a")
        val f1 = manager.request("/ab")
        val f2 = manager.request("/abc")

        assertEquals(listOf(0 to "/a", 1 to "/ab", 2 to "/abc"), sent)
        assertTrue(f0.isCancelled)
        assertTrue(f1.isCancelled)
        assertFalse(f2.isCancelled)
        assertEquals(2, manager.currentId)

        val items = listOf(SuggestionItem(1, 4, "abcd"))
        assertTrue(manager.onResponse(2, 1, 3, items))
        assertTrue(f2.isDone)
        assertEquals(items, f2.get().items)
        assertEquals(-1, manager.currentId)

        // Late reply for id 1 is ignored
        assertFalse(manager.onResponse(1, 1, 2, emptyList()))

        // Next request starts at id 0 again
        val fNext = manager.request("/x")
        assertEquals(0, manager.currentId)
        assertEquals(0 to "/x", sent.last())
        assertTrue(manager.onResponse(0, 1, 1, emptyList()))
        assertTrue(fNext.isDone)

        // Rule 20: response with id -1 when no request is pending raises packet handling error
        assertThrows<IllegalStateException> {
            manager.onResponse(-1, 0, 0, emptyList())
        }
    }

    @Test
    fun `unattended command vectors`() {
        val root = CommandNode26.Root()
        val say = CommandNode26.Literal("say")
        say.addChild(CommandNode26.Argument("message", MessageArgumentType, executable = true))
        val tp = CommandNode26.Literal("tp")
        tp.addChild(CommandNode26.Argument("target", EntityArgumentType(single = true, playersOnly = false), executable = true))
        val gamemode = CommandNode26.Literal("gamemode", restricted = true)
        gamemode.addChild(CommandNode26.Argument("mode", NamedValues.GAMEMODE, executable = true))
        val help = CommandNode26.Literal("help", executable = true)
        root.addChild(say).addChild(tp).addChild(gamemode).addChild(help)
        val dispatcher = CommandDispatcher(root)

        val level0 = CommandParseContext.normal(playerPermissionLevel = { 0 })
        val level4 = CommandParseContext.normal(playerPermissionLevel = { 4 })

        // unattended "say hi", level 0 -> signature required
        val sayOutcome = UnattendedCommandChecker.check("say hi", dispatcher, level0, hasFollowUpScreen = false)
        assertIs<UnattendedCommandOutcome.Confirm>(sayOutcome)
        assertEquals(UnattendedCommandOutcome.SIGNATURE_REQUIRED_KEY, sayOutcome.messageKey)
        assertIs<UnattendedCommandOutcome.Confirm.PrimaryButton.SuggestCommand>(sayOutcome.primaryButton)
        assertEquals("say hi", sayOutcome.command)

        // With follow-up screen -> copy to clipboard
        val sayFollowUp = UnattendedCommandChecker.check("say hi", dispatcher, level0, hasFollowUpScreen = true)
        assertIs<UnattendedCommandOutcome.Confirm>(sayFollowUp)
        assertIs<UnattendedCommandOutcome.Confirm.PrimaryButton.CopyToClipboard>(sayFollowUp.primaryButton)
        assertEquals("/say hi", sayFollowUp.primaryButton.copyText)

        // unattended "tp @p", level 0, tp not restricted -> parse errors (selector not allowed)
        val tpOutcome = UnattendedCommandChecker.check("tp @p", dispatcher, level0, hasFollowUpScreen = false)
        assertIs<UnattendedCommandOutcome.Confirm>(tpOutcome)
        assertEquals(UnattendedCommandOutcome.PARSE_ERRORS_KEY, tpOutcome.messageKey)
        assertIs<UnattendedCommandOutcome.Confirm.PrimaryButton.RunCommand>(tpOutcome.primaryButton)

        // unattended "gamemode creative", node restricted, level 4 -> permissions required
        val gmOutcome = UnattendedCommandChecker.check("gamemode creative", dispatcher, level4, hasFollowUpScreen = false)
        assertIs<UnattendedCommandOutcome.Confirm>(gmOutcome)
        assertEquals(UnattendedCommandOutcome.PERMISSIONS_REQUIRED_KEY, gmOutcome.messageKey)
        assertIs<UnattendedCommandOutcome.Confirm.PrimaryButton.RunCommand>(gmOutcome.primaryButton)

        // valid non-restricted without message args -> send unsigned
        val helpOutcome = UnattendedCommandChecker.check("help", dispatcher, level0, hasFollowUpScreen = false)
        assertEquals(UnattendedCommandOutcome.SendUnsigned("help"), helpOutcome)
    }

    @Test
    fun `signed message collection stops at root redirect while restriction check walks full chain`() {
        val root = CommandNode26.Root()
        val say = CommandNode26.Literal("say")
        say.addChild(CommandNode26.Argument("msg", MessageArgumentType, executable = true))
        val execute = CommandNode26.Literal("execute")
        val run = CommandNode26.Literal("run", redirect = root)
        execute.addChild(run)
        val tell = CommandNode26.Literal("tell", redirect = say)
        root.addChild(say).addChild(execute).addChild(tell)

        val dispatcher = CommandDispatcher(root)
        val ctx = CommandParseContext.normal(playerPermissionLevel = { 2 })

        // Redirect to non-root node collects message arg for both signing and restriction
        val tellParse = dispatcher.parse("tell hello world", ctx, 0)
        assertEquals(listOf("msg" to "hello world"), tellParse.collectMessageArguments(stopAtRootRedirect = true))
        assertEquals(listOf("msg" to "hello world"), tellParse.collectMessageArguments(stopAtRootRedirect = false))

        // Redirect back to root stops for signing (rule 12) but continues for messages_not_allowed (rule 29)
        val execParse = dispatcher.parse("execute run say hello", ctx, 0)
        assertTrue(execParse.collectMessageArguments(stopAtRootRedirect = true).isEmpty())
        assertEquals(listOf("msg" to "hello"), execParse.collectMessageArguments(stopAtRootRedirect = false))
    }

    @Test
    fun `input colors cover each character once when a redirect ends in an empty argument`() {
        val root = CommandNode26.Root()
        val teammsg = CommandNode26.Literal("teammsg")
        teammsg.addChild(CommandNode26.Argument("message", MessageArgumentType, executable = true))
        root.addChild(teammsg).addChild(CommandNode26.Literal("tm", redirect = teammsg))
        val ctx = CommandParseContext.normal(playerPermissionLevel = { 0 })

        val input = "/tm "
        val spans = CommandInputStyler.colorize(input, CommandDispatcher(root).parse(input, ctx, 1))
        assertEquals(listOf(ColoredSpan(0, 4, ChatColors.GRAY)), spans)
        assertEquals(input, CommandInputStyler.toComponent(input, CommandDispatcher(root).parse(input, ctx, 1)).message)
    }

    @Test
    fun `chat box order, custom completions, input colors, and box settings`() {
        // Rule 24: chat box order
        val unsorted = listOf(
            SuggestionItem(1, 3, "other_stone"),
            SuggestionItem(1, 3, "minecraft:stone"),
            SuggestionItem(1, 3, "stone_bricks"),
            SuggestionItem(1, 3, "cobble_stone"),
        )
        val sorted = SuggestionMatcher.sortForChatBox("/give st", unsorted)
        assertEquals(
            listOf("minecraft:stone", "stone_bricks", "other_stone", "cobble_stone"),
            sorted.map { it.text },
        )
        assertEquals(
            listOf("tester", "Tester"),
            SuggestionMatcher.sortForChatBox("/tell Te", listOf(SuggestionItem(6, 8, "Tester"), SuggestionItem(6, 8, "tester"))).map { it.text },
        )

        // Rules 25 & 26: custom chat completions + chat message completion
        val custom = CustomChatCompletions()
        custom.add(listOf("alpha", "beta"))
        custom.remove(listOf("alpha"))
        custom.add(listOf("gamma", "Alice"))
        val ctx = CommandParseContext.normal(
            playerPermissionLevel = { 0 },
            onlinePlayerNames = { listOf("Alice", "Bob") },
            customChatCompletions = { custom.snapshot() },
        )
        val chatSugs = SuggestionMatcher.suggestChatMessage("hello al", ctx, "hello al".length)
        assertEquals(listOf("Alice"), chatSugs.items.map { it.text })
        assertEquals(6, chatSugs.start)
        custom.set(listOf("only"))
        assertEquals(listOf("only"), custom.snapshot())

        // Rule 30: input text colors cycle aqua, yellow, green, light_purple, gold; unread red
        val root = CommandNode26.Root()
        val cmd = CommandNode26.Literal("cmd")
        val a1 = CommandNode26.Argument("a1", WordArgumentType)
        val a2 = CommandNode26.Argument("a2", WordArgumentType)
        val a3 = CommandNode26.Argument("a3", WordArgumentType)
        val a4 = CommandNode26.Argument("a4", WordArgumentType)
        val a5 = CommandNode26.Argument("a5", WordArgumentType)
        val a6 = CommandNode26.Argument("a6", WordArgumentType, executable = true)
        a5.addChild(a6); a4.addChild(a5); a3.addChild(a4); a2.addChild(a3); a1.addChild(a2); cmd.addChild(a1); root.addChild(cmd)
        val dispatcher = CommandDispatcher(root)

        val parsed = dispatcher.parse("/cmd one two three four five six extra", ctx, 1)
        val spans = CommandInputStyler.colorize("/cmd one two three four five six extra", parsed)
        val argSpans = spans.filter { it.color in CommandInputStyler.ARGUMENT_COLORS }
        assertEquals(
            listOf(ChatColors.AQUA, ChatColors.YELLOW, ChatColors.GREEN, ChatColors.LIGHT_PURPLE, ChatColors.GOLD, ChatColors.AQUA),
            argSpans.map { it.color },
        )
        assertEquals(ChatColors.RED, spans.last().color)

        // Rule 31: box settings & usage Y positions
        assertEquals(10, CommandBoxSettings.CHAT_SCREEN.visibleSuggestionLines)
        assertEquals(7, CommandBoxSettings.COMMAND_BLOCK.visibleSuggestionLines)
        assertEquals(0xD0000000.toInt(), CommandBoxSettings.CHAT_SCREEN.usageBackground)
        assertEquals(0x80000000.toInt(), CommandBoxSettings.COMMAND_BLOCK.usageBackground)
        assertEquals(300 - 27 - 24, CommandBoxSettings.CHAT_SCREEN.usageLineY(2, 300))
        assertEquals(72 + 24, CommandBoxSettings.COMMAND_BLOCK.usageLineY(2, 300))
    }

    @Test
    fun `chat completions follow the cursor while the message is not blank`() {
        val dispatcher = CommandDispatcher(CommandNode26.Root())
        val ctx = CommandParseContext.normal(
            playerPermissionLevel = { 0 },
            onlinePlayerNames = { listOf("Alice", "Bob") },
        )
        val ctrl = CommandBoxController(CommandBoxSettings.CHAT_SCREEN, { dispatcher }, { ctx })
        ctrl.update("hello", 0)
        assertEquals(listOf("Alice", "Bob"), ctrl.suggestions.map { it.text })
        assertTrue(ctrl.suggestions.all { it.start == 0 && it.end == 0 })
        ctrl.update("hello al", 8)
        assertEquals(listOf("Alice"), ctrl.suggestions.map { it.text })
        assertEquals(6, ctrl.suggestions.single().start)
        ctrl.update("   ", 1)
        assertTrue(ctrl.suggestions.isEmpty())
    }

    @Test
    fun `custom suggestion types 0 to 4`() {
        val reg = object : CommandRegistryView {
            override fun summonableEntityTypes(): List<Pair<ResourceLocation, org.libreblock.data.text.ChatComponent?>> =
                listOf(minecraft("pig") to TextComponent("Pig"), minecraft("creeper") to TextComponent("Creeper"))
        }
        val ctx = CommandParseContext.normal(
            playerPermissionLevel = { 0 },
            registries = reg,
            availableSounds = { listOf(minecraft("block.stone.break"), minecraft("entity.pig.ambient")) },
            postEffects = { listOf(minecraft("creeper"), minecraft("spider")) },
        )

        assertEquals(SuggestionResult.AskServer, CustomSuggestions.suggest(CustomSuggestionSpec.AskServer, ctx, SuggestionCollector("/s ", 3)))

        val sounds = CustomSuggestions.suggest(CustomSuggestionSpec.AvailableSounds, ctx, SuggestionCollector("/s break", 3)) as SuggestionResult.Local
        assertEquals(listOf("minecraft:block.stone.break"), sounds.items.map { it.text })

        val entities = CustomSuggestions.suggest(CustomSuggestionSpec.SummonableEntities, ctx, SuggestionCollector("/s pig", 3)) as SuggestionResult.Local
        assertEquals(listOf("minecraft:pig"), entities.items.map { it.text })
        assertEquals("Pig", entities.items.first().tooltip?.message)

        val effects = CustomSuggestions.suggest(CustomSuggestionSpec.PostEffects, ctx, SuggestionCollector("/s sp", 3)) as SuggestionResult.Local
        assertEquals(listOf("minecraft:spider"), effects.items.map { it.text })

        val lit = CustomSuggestions.suggest(CustomSuggestionSpec.Literal(listOf("foo_bar", "baz")), ctx, SuggestionCollector("/s bar", 3)) as SuggestionResult.Local
        assertEquals(listOf("foo_bar"), lit.items.map { it.text })
    }

    private fun colors(component: ChatComponent): List<Any?> = when (component) {
        is BaseComponent -> component.parts.flatMap { colors(it) }
        is TextComponent -> listOf(component.color)
        else -> emptyList()
    }

    @Test
    fun `unknown command line and server suggestions merged with local ones`() {
        val root = CommandNode26.Root()
        val give = CommandNode26.Literal("give")
            .addChild(CommandNode26.Literal("all", executable = true))
            .addChild(CommandNode26.Argument("who", WordArgumentType, executable = true, customSuggestion = CustomSuggestionSpec.AskServer))
        root.addChild(give)
        val dispatcher = CommandDispatcher(root)
        val sent = mutableListOf<Pair<Int, String>>()
        val manager = ServerSuggestionManager { id, input -> sent += id to input }
        val ctx = CommandParseContext.normal(playerPermissionLevel = { 0 })
        val language = LanguageFile("test", "minecraft", mutableMapOf("command.context.parse_error" to "%s at %s: %s"))
        val ctrl = CommandBoxController(CommandBoxSettings.CHAT_SCREEN, { dispatcher }, { ctx }, manager, language)

        ctrl.update("/foo")
        assertEquals("command.unknown.command at 1: /<--[HERE]", ctrl.usageLines.single().message)
        assertTrue(colors(ctrl.usageLines.single()).all { it == null })
        assertEquals(1, ctrl.usageStart)
        assertTrue(sent.isEmpty())

        var updates = 0
        ctrl.onAsyncUpdate = { updates++ }
        ctrl.update("/give ")
        assertEquals(listOf("all"), ctrl.suggestions.map { it.text })
        assertEquals(6, ctrl.usageStart)
        assertEquals(listOf(0 to "/give "), sent)
        assertEquals(emptyList<ChatComponent>(), ctrl.usageLines)
        manager.onResponse(0, 6, 0, listOf(SuggestionItem(6, 6, "Bob")))
        assertEquals(1, updates)
        assertEquals(listOf("all", "Bob"), ctrl.suggestions.map { it.text })
        assertEquals(listOf("<who>"), ctrl.usageLines.map { it.message })

        ctrl.update("/give a")
        ctrl.update("/give al")
        assertEquals(listOf(0 to "/give a", 1 to "/give al"), sent.drop(1))
        assertFalse(manager.onResponse(0, 6, 1, emptyList()))
        assertEquals(1, updates)
        assertTrue(manager.onResponse(1, 6, 2, listOf(SuggestionItem(6, 8, "Alice"))))
        assertEquals(listOf("all", "Alice"), ctrl.suggestions.map { it.text })
    }

    /** Servers before 1.13 answer without an id, so the newest request would get the answer to an older one. */
    @Test
    fun `one server suggestion request at a time where answers carry no id`() {
        val sent = mutableListOf<Pair<Int, String>>()
        var now = 0L
        val manager = ServerSuggestionManager({ true }, { now }) { id, input -> sent += id to input }
        val bob = listOf(SuggestionItem(5, 5, "Bob"))

        val first = manager.request("/tell B")
        val second = manager.request("/tell Bo")
        val third = manager.request("/tell Bob")
        assertTrue(first.isCancelled && second.isCancelled)
        assertEquals(listOf(0 to "/tell B"), sent)
        assertFalse(manager.onResponse(0, 6, 1, bob))
        assertFalse(third.isDone)
        assertEquals(listOf(0 to "/tell B", 2 to "/tell Bob"), sent)
        assertTrue(manager.onResponse(2, 6, 3, bob))
        assertEquals(SuggestionResult.Local(6, 9, bob), third.get())

        // an answer that never comes holds the next one up only for a while
        sent.clear()
        manager.request("/tell A")
        now += 500
        manager.request("/tell Al")
        assertEquals(1, sent.size)
        now += 501
        manager.request("/tell Ale")
        assertEquals(listOf("/tell A", "/tell Ale"), sent.map { it.second })
    }

    private fun pendingController(): Triple<CommandBoxController, ServerSuggestionManager, MutableList<() -> Unit>> {
        val root = CommandNode26.Root()
        root.addChild(CommandNode26.Literal("give")
            .addChild(CommandNode26.Literal("all", executable = true))
            .addChild(CommandNode26.Argument("who", WordArgumentType, executable = true, customSuggestion = CustomSuggestionSpec.AskServer)))
        val dispatcher = CommandDispatcher(root)
        val manager = ServerSuggestionManager { _, _ -> }
        val ctx = CommandParseContext.normal(playerPermissionLevel = { 0 })
        val queued = mutableListOf<() -> Unit>()
        val ctrl = CommandBoxController(CommandBoxSettings.CHAT_SCREEN, { dispatcher }, { ctx }, manager)
        ctrl.replyExecutor = { queued += it }
        return Triple(ctrl, manager, queued)
    }

    @Test
    fun `a server reply is published on the editor queue only while the editor still shows its text and caret`() {
        val (ctrl, manager, queued) = pendingController()
        var editor = "/give " to 6
        var updates = 0
        ctrl.editorState = { editor }
        ctrl.onAsyncUpdate = { updates++ }

        ctrl.update("/give ")
        assertTrue(manager.onResponse(0, 6, 0, listOf(SuggestionItem(6, 6, "Bob"))))
        assertEquals(listOf("all"), ctrl.suggestions.map { it.text })
        assertEquals(1, queued.size)
        queued.removeAt(0)()
        assertEquals(listOf("all", "Bob"), ctrl.suggestions.map { it.text })
        assertEquals(listOf("<who>"), ctrl.usageLines.map { it.message })
        assertEquals(1, updates)

        // the editor took a text no update saw, as a dot command or a Tab cycle puts in
        ctrl.update("/give ")
        editor = ".help" to 5
        assertTrue(manager.onResponse(0, 6, 0, listOf(SuggestionItem(6, 6, "Carol"))))
        queued.removeAt(0)()
        assertEquals(listOf("all"), ctrl.suggestions.map { it.text })
        assertEquals(1, updates)

        // same text, caret moved without an update
        editor = "/give " to 6
        ctrl.update("/give ")
        editor = "/give " to 3
        assertTrue(manager.onResponse(0, 6, 0, listOf(SuggestionItem(6, 6, "Dave"))))
        queued.removeAt(0)()
        assertEquals(listOf("all"), ctrl.suggestions.map { it.text })
        assertEquals(1, updates)

        // a newer update between the reply and its turn on the queue
        editor = "/give " to 6
        ctrl.update("/give ")
        assertTrue(manager.onResponse(0, 6, 0, listOf(SuggestionItem(6, 6, "Erin"))))
        ctrl.update("/give ")
        queued.removeAt(0)()
        assertEquals(listOf("all"), ctrl.suggestions.map { it.text })
        assertEquals(1, updates)
        assertTrue(queued.isEmpty())
    }

    @Test
    fun `usage lines of the previous text are cleared while a reply is pending`() {
        val (ctrl, manager, queued) = pendingController()
        ctrl.update("/foo")
        assertEquals(1, ctrl.usageLines.size)
        ctrl.update("/give ")
        assertEquals(emptyList<ChatComponent>(), ctrl.usageLines)
        assertTrue(manager.onResponse(0, 6, 0, emptyList()))
        queued.single()()
        assertEquals(listOf("<who>"), ctrl.usageLines.map { it.message })
    }

    @Test
    fun `usage lines of a chat message are anchored at the start`() {
        val dispatcher = CommandDispatcher(CommandNode26.Root().apply { addChild(CommandNode26.Literal("give", executable = true)) })
        val ctrl = CommandBoxController(CommandBoxSettings.CHAT_SCREEN, { dispatcher }, { CommandParseContext.normal(playerPermissionLevel = { 0 }) })
        ctrl.update("/give")
        assertEquals(1, ctrl.usageStart)
        ctrl.update("hello")
        assertEquals(0, ctrl.usageStart)
    }

    @Test
    fun `command block suggestions start after the optional slash`() {
        val say = CommandNode26.Literal("say").addChild(CommandNode26.Argument("message", MessageArgumentType, executable = true))
        val dispatcher = CommandDispatcher(CommandNode26.Root().apply { addChild(say) })
        val context = CommandParseContext.normal(playerPermissionLevel = { 2 })
        val ctrl = CommandBoxController(CommandBoxSettings.COMMAND_BLOCK, { dispatcher }, { context })

        for ((text, cursor) in listOf("" to 0, "say hi" to 0, "say hi" to 1, "say @e[" to 0, "/say hi" to 1)) {
            ctrl.update(text, cursor)
            val start = if (text.startsWith("/")) 1 else 0
            assertEquals(listOf(SuggestionItem(start, cursor, "say")), ctrl.suggestions, "Input '$text' at $cursor")
        }
        ctrl.update("say hi", 4)
        assertEquals(listOf("<message>"), ctrl.usageLines.map { it.plain })
        ctrl.update("/say hi", 5)
        assertEquals(listOf("<message>"), ctrl.usageLines.map { it.plain })
        ctrl.update("/say hi", 0)
        assertTrue(ctrl.suggestions.isEmpty())
        assertTrue(ctrl.usageLines.isEmpty())
    }

    @Test
    fun `command block box parses the command after the optional slash`() {
        val dispatcher = CommandDispatcher(CommandNode26.Root().apply { addChild(CommandNode26.Literal("give", executable = true)) })
        val ctrl = CommandBoxController(CommandBoxSettings.COMMAND_BLOCK, { dispatcher }, { CommandParseContext.normal(playerPermissionLevel = { 0 }) })
        for (text in listOf("give", "/give")) {
            val parse = ctrl.parse(text)
            assertTrue(parse.isValid(), text)
            ctrl.update(text)
            assertSame(parse, ctrl.parse(text), text)
        }
        assertEquals(1, ctrl.parse("//give").reader.cursor)
    }

    @Test
    fun `chat box disallow restrictions block submit`() {
        val root = CommandNode26.Root()
        val say = CommandNode26.Literal("say").addChild(CommandNode26.Argument("msg", MessageArgumentType, executable = true))
        root.addChild(say)
        val dispatcher = CommandDispatcher(root)

        val noCommands = CommandParseContext.normal(playerPermissionLevel = { 0 }, canSendCommands = { false }, canSendMessages = { true })
        val ctrl1 = CommandBoxController(CommandBoxSettings.CHAT_SCREEN, { dispatcher }, { noCommands })
        ctrl1.update("/say hi")
        assertTrue(ctrl1.submissionBlocked)
        assertTrue(ctrl1.usageLines.any { "chat_screen.commands_not_allowed" in it.message })

        val noMessages = CommandParseContext.normal(playerPermissionLevel = { 0 }, canSendCommands = { true }, canSendMessages = { false })
        val ctrl2 = CommandBoxController(CommandBoxSettings.CHAT_SCREEN, { dispatcher }, { noMessages })
        ctrl2.update("/say hi")
        assertTrue(ctrl2.submissionBlocked)
        assertTrue(ctrl2.usageLines.any { "chat_screen.messages_not_allowed" in it.message })
        ctrl2.update("hi")
        assertTrue(ctrl2.usageLines.any { "chat_screen.messages_not_allowed" in it.message })
        ctrl2.update("  ")
        assertTrue(ctrl2.usageLines.isEmpty())
        ctrl2.update("")
        assertTrue(ctrl2.usageLines.isEmpty())
    }

    /** Rule 31 and the ui/book-sign-edit command block vectors. */
    @Test
    fun `suggestion list is hidden at start in chat and follows the command suggestions option`() {
        var automatic = true
        val chat = SuggestionListState(CommandBoxSettings.CHAT_SCREEN) { automatic }
        assertFalse(chat.shown)
        chat.start()
        assertFalse(chat.shown)
        chat.edit()
        assertTrue(chat.shown)
        chat.hide()
        assertFalse(chat.shown)

        automatic = false
        chat.edit()
        assertFalse(chat.shown)
        chat.start()
        assertFalse(chat.shown)

        val block = SuggestionListState(CommandBoxSettings.COMMAND_BLOCK) { automatic }
        block.start()
        assertFalse(block.shown)
        block.edit()
        assertFalse(block.shown)
        automatic = true
        block.start()
        assertTrue(block.shown)
        block.hide()
        block.edit()
        assertTrue(block.shown)
    }
}
