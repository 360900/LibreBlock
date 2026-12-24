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

import org.libreblock.commands.CommandCheck
import org.libreblock.data.language.LanguageUtil
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.util.MonotonicClock
import java.util.Locale
import java.util.concurrent.CompletableFuture
import java.util.regex.Pattern

enum class RegistrySuggestionKind {
    TAGS_WITH_HASH,
    TAGS_PLAIN,
    ELEMENTS,
    ALL,
}

object SuggestionMatcher {
    private val WHITESPACE_PATTERN = Pattern.compile("(\\s+)")

    /** Rule 15: candidate starts with typed text at index 0 or right after '.', '_' or '/'. */
    fun matchesSplitPoint(candidate: String, typed: String): Boolean {
        val lowerCandidate = candidate.lowercase(Locale.ROOT)
        val lowerTyped = typed.lowercase(Locale.ROOT)
        return matchesSubStr(lowerTyped, lowerCandidate)
    }

    fun matchesSubStr(typedLower: String, candidateLower: String): Boolean {
        if (typedLower.isEmpty()) return true
        var index = 0
        while (true) {
            if (candidateLower.startsWith(typedLower, index)) return true
            val next = nextSplitIndex(candidateLower, index)
            if (next < 0) return false
            index = next + 1
        }
    }

    private fun nextSplitIndex(s: String, from: Int): Int {
        var best = -1
        for (sep in charArrayOf('.', '_', '/')) {
            val idx = s.indexOf(sep, from)
            if (idx >= 0 && (best < 0 || idx < best)) best = idx
        }
        return best
    }

    /** Rule 16: Identifier match. */
    fun matchesIdentifier(id: ResourceLocation, typed: String): Boolean {
        val lowerTyped = typed.lowercase(Locale.ROOT)
        val full = id.toString().lowercase(Locale.ROOT)
        if (':' in lowerTyped) {
            return matchesSubStr(lowerTyped, full)
        }
        return matchesSubStr(lowerTyped, id.namespace.lowercase(Locale.ROOT)) ||
            matchesSubStr(lowerTyped, id.path.lowercase(Locale.ROOT))
    }

    /** Rule 17: Prefixed tag/identifier match (prefix e.g. "#", "!", "!#"). */
    fun filterPrefixedIdentifiers(
        ids: Iterable<ResourceLocation>,
        typed: String,
        prefix: String = "#",
        onMatch: (ResourceLocation, String) -> Unit,
    ) {
        val lowerTyped = typed.lowercase(Locale.ROOT)
        val lowerPrefix = prefix.lowercase(Locale.ROOT)
        if (lowerTyped.isEmpty()) {
            for (id in ids) onMatch(id, prefix + id.toString())
            return
        }
        val common = commonPrefixLength(lowerTyped, lowerPrefix)
        if (common == 0) return
        val rest = lowerTyped.substring(common)
        for (id in ids) {
            if (matchesIdentifier(id, rest)) {
                onMatch(id, prefix + id.toString())
            }
        }
    }

    private fun commonPrefixLength(a: String, b: String): Int {
        val max = minOf(a.length, b.length)
        var i = 0
        while (i < max && a[i] == b[i]) i++
        return i
    }

    fun suggestStrings(candidates: Iterable<String>, builder: SuggestionCollector): SuggestionResult.Local {
        val typed = builder.remainingLowercase
        for (candidate in candidates) {
            if (matchesSubStr(typed, candidate.lowercase(Locale.ROOT))) {
                builder.suggest(candidate)
            }
        }
        return builder.build()
    }

    fun suggestIdentifiers(
        ids: Iterable<ResourceLocation>,
        builder: SuggestionCollector,
        tooltipProvider: ((ResourceLocation) -> ChatComponent?)? = null,
    ): SuggestionResult.Local {
        val typed = builder.remainingLowercase
        for (id in ids) {
            if (matchesIdentifier(id, typed)) {
                builder.suggest(id.toString(), tooltipProvider?.invoke(id))
            }
        }
        return builder.build()
    }

    /** Rules 18 & 22: Registry suggestions. Missing registry asks the server. */
    fun suggestRegistry(
        registry: ResourceLocation,
        kind: RegistrySuggestionKind,
        context: CommandParseContext,
        builder: SuggestionCollector,
    ): SuggestionResult {
        if (!context.registries.hasLookupRegistry(registry)) {
            return SuggestionResult.AskServer
        }
        val typed = builder.remainingLowercase
        when (kind) {
            RegistrySuggestionKind.TAGS_WITH_HASH -> {
                filterPrefixedIdentifiers(context.registries.tagIds(registry), typed, "#") { _, text ->
                    builder.suggest(text)
                }
            }

            RegistrySuggestionKind.TAGS_PLAIN -> {
                suggestIdentifiers(context.registries.tagIds(registry), builder)
            }

            RegistrySuggestionKind.ELEMENTS -> {
                suggestIdentifiers(context.registries.elementIds(registry), builder)
            }

            RegistrySuggestionKind.ALL -> {
                filterPrefixedIdentifiers(context.registries.tagIds(registry), typed, "#") { _, text ->
                    builder.suggest(text)
                }
                suggestIdentifiers(context.registries.elementIds(registry), builder)
            }
        }
        return builder.build()
    }

    /** Rule 24: Start index of the last word (after last \s+ run) in text up to cursor. */
    fun lastWordStart(text: String): Int {
        if (text.isEmpty()) return 0
        val matcher = WHITESPACE_PATTERN.matcher(text)
        var start = 0
        while (matcher.find()) {
            start = matcher.end()
        }
        return start
    }

    /** Rule 24: Chat box suggestion order. */
    fun sortForChatBox(inputUpToCursor: String, suggestions: List<SuggestionItem>): List<SuggestionItem> {
        val lastWord = inputUpToCursor.substring(lastWordStart(inputUpToCursor)).lowercase(Locale.ROOT)
        val mcPrefix = "minecraft:$lastWord"
        val preferred = mutableListOf<SuggestionItem>()
        val rest = mutableListOf<SuggestionItem>()
        for (item in suggestions) {
            if (item.text.startsWith(lastWord) || item.text.startsWith(mcPrefix)) {
                preferred += item
            } else {
                rest += item
            }
        }
        return preferred + rest
    }

    /** Rule 26: Chat message completions (online players + custom completions, deduplicated). */
    fun suggestChatMessage(text: String, context: CommandParseContext, cursor: Int): SuggestionResult.Local {
        if (text.isBlank()) return SuggestionResult.EMPTY
        val inputUpToCursor = text.substring(0, minOf(cursor, text.length))
        val wordStart = lastWordStart(inputUpToCursor)
        val collector = SuggestionCollector(inputUpToCursor, wordStart)
        val candidates = LinkedHashSet<String>()
        candidates.addAll(context.onlinePlayerNames())
        candidates.addAll(context.customChatCompletions())
        val typed = collector.remainingLowercase
        for (candidate in candidates) {
            if (matchesSubStr(typed, candidate.lowercase(Locale.ROOT))) {
                collector.suggest(candidate)
            }
        }
        return collector.build()
    }
}

object CustomSuggestions {
    /** Rule 21: Custom suggestion types 0 to 4. */
    fun suggest(
        spec: CustomSuggestionSpec,
        context: CommandParseContext,
        builder: SuggestionCollector,
    ): SuggestionResult = when (spec) {
        CustomSuggestionSpec.AskServer -> SuggestionResult.AskServer
        CustomSuggestionSpec.AvailableSounds -> SuggestionMatcher.suggestIdentifiers(context.availableSounds(), builder)
        CustomSuggestionSpec.SummonableEntities -> {
            val typed = builder.remainingLowercase
            for ((id, name) in context.registries.summonableEntityTypes()) {
                if (SuggestionMatcher.matchesIdentifier(id, typed)) {
                    builder.suggest(id.toString(), name)
                }
            }
            builder.build()
        }

        CustomSuggestionSpec.PostEffects -> SuggestionMatcher.suggestIdentifiers(context.postEffects(), builder)
        is CustomSuggestionSpec.Literal -> SuggestionMatcher.suggestStrings(spec.values, builder)
    }
}

/** Rule 19: Coordinate suggestions for block_pos, column_pos, vec3, vec2. */
object CoordinateSuggester {
    private val SINGLE_SPACE = Pattern.compile(" ")

    fun suggest3D(
        builder: SuggestionCollector,
        integerTarget: Boolean,
        context: CommandParseContext,
        validator: (String) -> Boolean,
    ): SuggestionResult.Local {
        val remaining = builder.remaining
        val triple = sourceTriple(remaining, integerTarget, context)
        val candidates = mutableListOf<String>()
        if (remaining.isEmpty()) {
            val full = "${triple[0]} ${triple[1]} ${triple[2]}"
            if (validator(full)) {
                candidates += triple[0]
                candidates += "${triple[0]} ${triple[1]}"
                candidates += full
            }
        } else {
            val fields = SINGLE_SPACE.split(remaining, 0)
            when (fields.size) {
                1 -> {
                    val full = "${fields[0]} ${triple[1]} ${triple[2]}"
                    if (validator(full)) {
                        candidates += "${fields[0]} ${triple[1]}"
                        candidates += full
                    }
                }

                2 -> {
                    val full = "${fields[0]} ${fields[1]} ${triple[2]}"
                    if (validator(full)) {
                        candidates += full
                    }
                }
            }
        }
        return SuggestionMatcher.suggestStrings(candidates, builder)
    }

    fun suggest2D(
        builder: SuggestionCollector,
        integerTarget: Boolean,
        context: CommandParseContext,
        validator: (String) -> Boolean,
    ): SuggestionResult.Local {
        val remaining = builder.remaining
        val triple = sourceTriple(remaining, integerTarget, context)
        val x = triple[0]
        val z = triple[2]
        val candidates = mutableListOf<String>()
        if (remaining.isEmpty()) {
            val full = "$x $z"
            if (validator(full)) {
                candidates += x
                candidates += full
            }
        } else {
            val fields = SINGLE_SPACE.split(remaining, 0)
            if (fields.size == 1) {
                val full = "${fields[0]} $z"
                if (validator(full)) {
                    candidates += full
                }
            }
        }
        return SuggestionMatcher.suggestStrings(candidates, builder)
    }

    private fun sourceTriple(remaining: String, integerTarget: Boolean, context: CommandParseContext): Array<String> {
        if (remaining.startsWith('^')) {
            return arrayOf("^", "^", "^")
        }
        if (integerTarget) {
            val pos = context.targetedBlockPos()
            if (pos != null && pos.size >= 3) {
                return arrayOf(pos[0].toString(), pos[1].toString(), pos[2].toString())
            }
        } else {
            val hit = context.targetedHitPos()
            if (hit != null && hit.size >= 3) {
                return arrayOf(format2(hit[0]), format2(hit[1]), format2(hit[2]))
            }
        }
        return arrayOf("~", "~", "~")
    }

    private fun format2(value: Double): String = String.format(Locale.ROOT, "%.2f", value)
}

/**
 * Rule 20: Server-requested suggestions state machine.
 * [single]: the answers do not say which request they belong to, so only one is on the way at a time and the latest text waits for its answer.
 */
class ServerSuggestionManager(
    private val single: () -> Boolean = { false },
    private val millis: () -> Long = { MonotonicClock.millis },
    private val sendRequest: (id: Int, fullInput: String) -> Unit,
) {
    var currentId: Int = -1
        private set
    private var pending: CompletableFuture<SuggestionResult.Local>? = null

    /** The request without an answer yet, when it was sent, and the text waiting behind it. */
    private var sentId = NONE
    private var sentAt = 0L
    private var held: String? = null

    @Synchronized
    fun request(fullInput: String): CompletableFuture<SuggestionResult.Local> {
        pending?.cancel(false)
        currentId += 1
        val future = CompletableFuture<SuggestionResult.Local>()
        pending = future
        if (sentId != NONE && single() && millis() - sentAt < LOST_MILLIS) {
            held = fullInput
        } else {
            send(fullInput)
        }
        return future
    }

    private fun send(fullInput: String) {
        held = null
        sentId = currentId
        sentAt = millis()
        sendRequest(currentId, fullInput)
    }

    @Synchronized
    fun onResponse(id: Int, start: Int, length: Int, items: List<SuggestionItem>): Boolean {
        if (id == sentId) sentId = NONE
        held?.let { send(it); return false }
        if (id != currentId) return false
        val future = pending
            ?: throw IllegalStateException("Received command_suggestions for id $id with no pending request")
        pending = null
        currentId = -1
        future.complete(SuggestionResult.Local(start, start + length, items))
        return true
    }

    private companion object {
        const val NONE = -1

        /** Without an answer for this long, none is expected any more. */
        const val LOST_MILLIS = 1000L
    }
}

/** Rule 25: Custom chat completions set. */
class CustomChatCompletions {
    private val entries = LinkedHashSet<String>()

    @Synchronized
    fun add(values: Iterable<String>) {
        entries.addAll(values)
    }

    @Synchronized
    fun remove(values: Iterable<String>) {
        entries.removeAll(values.toSet())
    }

    @Synchronized
    fun set(values: Iterable<String>) {
        entries.clear()
        entries.addAll(values)
    }

    @Synchronized
    fun snapshot(): List<String> = entries.toList()
}

/** Rule 13: Unattended command confirmation check. */
sealed interface UnattendedCommandOutcome {
    data class SendUnsigned(val command: String) : UnattendedCommandOutcome

    data class Confirm(
        val titleKey: String = TITLE_KEY,
        val messageKey: String,
        val command: String,
        val primaryButton: PrimaryButton,
        val cancelButtonKey: String,
    ) : UnattendedCommandOutcome {
        sealed interface PrimaryButton {
            data class RunCommand(val key: String = RUN_COMMAND_KEY) : PrimaryButton
            data class SuggestCommand(val key: String = SUGGEST_COMMAND_KEY) : PrimaryButton
            data class CopyToClipboard(val copyText: String) : PrimaryButton
        }
    }

    companion object {
        const val TITLE_KEY = "multiplayer.confirm_command.title"
        const val PARSE_ERRORS_KEY = "multiplayer.confirm_command.parse_errors"
        const val SIGNATURE_REQUIRED_KEY = "multiplayer.confirm_command.signature_required"
        const val PERMISSIONS_REQUIRED_KEY = "multiplayer.confirm_command.permissions_required"
        const val RUN_COMMAND_KEY = "multiplayer.confirm_command.run_command"
        const val SUGGEST_COMMAND_KEY = "multiplayer.confirm_command.suggest_command"
        const val BACK_KEY = "gui.back"
        const val CANCEL_KEY = "gui.cancel"
    }
}

object UnattendedCommandChecker {
    fun check(
        rawCommand: String,
        dispatcher: CommandDispatcher,
        normalContext: CommandParseContext,
        hasFollowUpScreen: Boolean,
        hadOpenScreen: Boolean = hasFollowUpScreen,
    ): UnattendedCommandOutcome {
        val command = rawCommand.removePrefix("/")
        val cancelKey = if (hadOpenScreen) UnattendedCommandOutcome.BACK_KEY else UnattendedCommandOutcome.CANCEL_KEY
        val run = UnattendedCommandOutcome.Confirm.PrimaryButton.RunCommand()
        return when (CommandCheck.check(dispatcher, command, normalContext)) {
            CommandCheck.Results.NO_ISSUES -> UnattendedCommandOutcome.SendUnsigned(command)
            CommandCheck.Results.PARSE_ERRORS -> UnattendedCommandOutcome.Confirm(messageKey = UnattendedCommandOutcome.PARSE_ERRORS_KEY, command = command, primaryButton = run, cancelButtonKey = cancelKey)
            CommandCheck.Results.PERMISSIONS_REQUIRED -> UnattendedCommandOutcome.Confirm(messageKey = UnattendedCommandOutcome.PERMISSIONS_REQUIRED_KEY, command = command, primaryButton = run, cancelButtonKey = cancelKey)
            CommandCheck.Results.SIGNATURE_REQUIRED -> UnattendedCommandOutcome.Confirm(
                messageKey = UnattendedCommandOutcome.SIGNATURE_REQUIRED_KEY,
                command = command,
                primaryButton = if (!hasFollowUpScreen && normalContext.canSendCommands()) UnattendedCommandOutcome.Confirm.PrimaryButton.SuggestCommand() else UnattendedCommandOutcome.Confirm.PrimaryButton.CopyToClipboard(copyText = "/$command"),
                cancelButtonKey = cancelKey,
            )
        }
    }
}

/** Rule 31: Chat screen vs command block edit box settings. */
data class CommandBoxSettings(
    val commandsOnly: Boolean,
    val visibleSuggestionLines: Int,
    val anchorBottom: Boolean,
    val usageBackground: Int,
    val suggestionsShownAtStart: Boolean,
) {
    fun usageLineY(index: Int, screenHeight: Int): Int =
        if (anchorBottom) screenHeight - BOTTOM_USAGE_OFFSET - LINE_HEIGHT * index
        else TOP_USAGE_OFFSET + LINE_HEIGHT * index

    companion object {
        const val LINE_HEIGHT = 12
        const val BOTTOM_USAGE_OFFSET = 27
        const val TOP_USAGE_OFFSET = 72

        val CHAT_SCREEN = CommandBoxSettings(
            commandsOnly = false,
            visibleSuggestionLines = 10,
            anchorBottom = true,
            usageBackground = 0xD0000000.toInt(),
            suggestionsShownAtStart = false,
        )

        val COMMAND_BLOCK = CommandBoxSettings(
            commandsOnly = true,
            visibleSuggestionLines = 7,
            anchorBottom = false,
            usageBackground = 0x80000000.toInt(),
            suggestionsShownAtStart = true,
        )
    }
}

/** Whether a command block box shows its suggestion list (rule 31, ui/book-sign-edit): at start only where the box says so, after an edit when Command Suggestions is on, and not after Escape. */
class SuggestionListState(private val settings: CommandBoxSettings, private val automatic: () -> Boolean) {
    var shown = false
        private set

    fun start() {
        shown = settings.suggestionsShownAtStart && automatic()
    }

    fun edit() {
        shown = automatic()
    }

    fun hide() {
        shown = false
    }
}

/** Rule 32: Narration keys. */
object CommandNarrationKeys {
    const val SUGGESTION = "narration.suggestion"
    const val SUGGESTION_TOOLTIP = "narration.suggestion.tooltip"
    const val USAGE_CYCLE_HIDABLE = "narration.suggestion.usage.cycle.hidable"
    const val USAGE_CYCLE_FIXED = "narration.suggestion.usage.cycle.fixed"
    const val USAGE_FILL_HIDABLE = "narration.suggestion.usage.fill.hidable"
    const val USAGE_FILL_FIXED = "narration.suggestion.usage.fill.fixed"
}

/** Rule 30: Input text coloring. */
data class ColoredSpan(val start: Int, val end: Int, val color: RGBAColor)

object CommandInputStyler {
    val ARGUMENT_COLORS: List<RGBAColor> = listOf(
        ChatColors.AQUA,
        ChatColors.YELLOW,
        ChatColors.GREEN,
        ChatColors.LIGHT_PURPLE,
        ChatColors.GOLD,
    )

    fun colorize(input: String, parse: CommandParseResult): List<ColoredSpan> {
        val spans = mutableListOf<ColoredSpan>()
        var cursor = 0
        val last = parse.lastContext()
        var colorIndex = 0
        for (parsed in last.nodes) {
            if (parsed.node !is CommandNode26.Argument) continue
            val start = maxOf(parsed.start, cursor)
            val end = minOf(parsed.end, input.length)
            if (start > cursor) {
                spans += ColoredSpan(cursor, start, ChatColors.GRAY)
                cursor = start
            }
            if (end > start) {
                val color = ARGUMENT_COLORS[colorIndex % ARGUMENT_COLORS.size]
                spans += ColoredSpan(start, end, color)
                cursor = end
            }
            colorIndex++
        }
        val unreadStart = minOf(parse.reader.cursor, input.length)
        if (unreadStart > cursor) {
            spans += ColoredSpan(cursor, unreadStart, ChatColors.GRAY)
            cursor = unreadStart
        }
        if (parse.reader.canRead() && cursor < input.length) {
            spans += ColoredSpan(cursor, input.length, ChatColors.RED)
        } else if (cursor < input.length) {
            spans += ColoredSpan(cursor, input.length, ChatColors.GRAY)
        }
        return spans
    }

    fun toComponent(input: String, parse: CommandParseResult): ChatComponent {
        val base = BaseComponent()
        for (span in colorize(input, parse)) {
            if (span.end > span.start) {
                base += TextComponent(input.substring(span.start, span.end)).color(span.color)
            }
        }
        return base
    }
}

/** Rules 9, 10, 14, 27, 28, 29: Stateful chat / command box controller. */
class CommandBoxController(
    val settings: CommandBoxSettings,
    private val dispatcherProvider: () -> CommandDispatcher,
    private val contextProvider: () -> CommandParseContext,
    private val serverSuggestions: ServerSuggestionManager? = null,
    private val translator: Translator? = null,
) {
    private var cachedText: String? = null
    var currentParse: CommandParseResult? = null
        private set
    var usageLines: List<ChatComponent> = emptyList()
        private set
    var suggestions: List<SuggestionItem> = emptyList()
        private set
    var submissionBlocked: Boolean = false
        private set

    /** The red lines saying the typed kind of input is not allowed, part of [usageLines]; they stay while hidden suggestions hide the usage hints. */
    var restrictionLines: List<ChatComponent> = emptyList()
        private set

    /** Text index the usage lines are anchored at: the start of the argument at the cursor, 0 for a chat message (ui/screens statement 58). */
    var usageStart = 0
        private set
    var onAsyncUpdate: (() -> Unit)? = null

    /** Runs a server reply on the thread that owns the editor; without one the reply is used where it arrives. */
    var replyExecutor: ((() -> Unit) -> Unit)? = null

    /** The editor's current text and caret: a server reply for another text or caret is dropped. */
    var editorState: (() -> Pair<String, Int>)? = null
    private var generation = 0

    fun isCommandInput(text: String): Boolean = settings.commandsOnly || text.startsWith("/")

    /** Where the command in [text] starts: after an optional leading slash. */
    private fun commandStart(text: String) = if (text.startsWith("/")) 1 else 0

    /** The last parse when it was for [text] and the command tree in use now, null otherwise. */
    private fun parseOf(text: String): CommandParseResult? = currentParse?.takeIf { cachedText == text && it.treeRoot === dispatcherProvider().root }

    /** The parse of the command [text] against the command tree in use now, reusing the last one. */
    fun parse(text: String): CommandParseResult = parseOf(text) ?: dispatcherProvider().parse(text, contextProvider(), commandStart(text)).also {
        cachedText = text
        currentParse = it
    }

    /** Whether the command [text] may not be submitted now. */
    fun blocksCommand(text: String): Boolean {
        val context = contextProvider()
        return !context.canSendCommands() || !context.canSendMessages() && needsMessages(text)
    }

    /** Whether the command [text] has a message argument, following redirects to the root. */
    fun needsMessages(text: String) = parse(text).collectMessageArguments(stopAtRootRedirect = false).isNotEmpty()

    fun update(text: String, cursor: Int = text.length) {
        val dispatcher = dispatcherProvider()
        val context = contextProvider()
        val isCommand = isCommandInput(text)
        val generation = ++this.generation

        if (!isCommand) {
            cachedText = text
            currentParse = null
            usageLines = emptyList()
            usageStart = 0
            submissionBlocked = !context.canSendMessages()
            if (submissionBlocked && text.isNotBlank()) {
                usageLines = listOf(translateRed("chat_screen.messages_not_allowed"))
            }
            restrictionLines = usageLines
            val upToCursor = text.substring(0, minOf(cursor, text.length))
            val chatSuggestions = SuggestionMatcher.suggestChatMessage(text, context, cursor)
            suggestions = SuggestionMatcher.sortForChatBox(upToCursor, chatSuggestions.items)
            return
        }

        val parse = parse(text)

        val restrictionLines = mutableListOf<ChatComponent>()
        var blocked = false
        if (!context.canSendCommands()) {
            restrictionLines += translateRed("chat_screen.commands_not_allowed")
            blocked = true
        }
        if (!context.canSendMessages() && needsMessages(text)) {
            restrictionLines += translateRed("chat_screen.messages_not_allowed")
            blocked = true
        }
        submissionBlocked = blocked
        this.restrictionLines = restrictionLines
        usageStart = try {
            minOf(dispatcher.findSuggestionContext(parse.context, cursor).startPos, cursor, text.length)
        } catch (_: IllegalStateException) {
            0
        }

        if (cursor < commandStart(text)) {
            suggestions = emptyList()
            usageLines = restrictionLines
            return
        }

        val result = dispatcher.getCompletionSuggestions(parse, cursor, context)
        val upToCursor = text.substring(0, minOf(cursor, text.length))
        fun show(items: List<SuggestionItem>) {
            suggestions = SuggestionMatcher.sortForChatBox(upToCursor, items)
            usageLines = restrictionLines + buildUsageLines(text, cursor, parse, suggestions, dispatcher, context)
        }
        val request = if (result.askServer) serverSuggestions?.request(text) else null
        if (request == null) return show(result.local.items)
        suggestions = SuggestionMatcher.sortForChatBox(upToCursor, result.local.items)
        usageLines = restrictionLines
        request.thenAccept { remote ->
            val publish = publish@{
                if (generation != this.generation) return@publish
                if (editorState?.invoke()?.let { (current, caret) -> current == text && caret == cursor } == false) return@publish
                show(CommandDispatcher.mergeSuggestions(text, listOf(result.local, remote).filter { it.items.isNotEmpty() }).items)
                onAsyncUpdate?.invoke()
            }
            replyExecutor?.invoke(publish) ?: publish()
        }
    }

    /** Rules 27 & 28: rebuild usage and error lines; error lines carry no colour and draw white (ui/screens statement 58). */
    fun buildUsageLines(
        text: String,
        cursor: Int,
        parse: CommandParseResult,
        readySuggestions: List<SuggestionItem>,
        dispatcher: CommandDispatcher,
        context: CommandParseContext,
    ): List<ChatComponent> {
        val lines = mutableListOf<ChatComponent>()
        var hasTrailingText = false

        if (cursor == text.length) {
            if (readySuggestions.isEmpty() && parse.exceptions.isNotEmpty()) {
                var literalMismatches = 0
                for ((_, error) in parse.exceptions) {
                    if (error.key == "argument.literal.incorrect") {
                        literalMismatches++
                    } else {
                        lines += error.toComponent(translator)
                    }
                }
                if (literalMismatches > 0) {
                    lines += CommandSyntaxError.at(parse.reader, "command.unknown.argument").toComponent(translator)
                }
            } else if (parse.reader.canRead()) {
                hasTrailingText = true
            }
        }

        if (lines.isEmpty()) {
            val nodeBeforeCursor = try {
                dispatcher.findSuggestionContext(parse.context, cursor).parent
            } catch (_: IllegalStateException) {
                parse.treeRoot
            }
            val smartUsage = dispatcher.getSmartUsage(nodeBeforeCursor, context)
            for ((child, usage) in smartUsage) {
                if (child is CommandNode26.Literal) continue
                lines += TextComponent(usage).color(ChatColors.GRAY)
            }
            if (lines.isEmpty() && hasTrailingText) {
                val error = when {
                    parse.exceptions.size == 1 -> parse.exceptions.values.first()
                    parse.context.isRangeEmpty -> CommandSyntaxError.at(parse.reader, "command.unknown.command")
                    else -> CommandSyntaxError.at(parse.reader, "command.unknown.argument")
                }
                lines += error.toComponent(translator)
            }
        }

        return lines
    }

    private fun translateRed(key: String): ChatComponent {
        val comp = translator?.forceTranslate(minecraft(key))
            ?: LanguageUtil.getFallbackTranslation(minecraft(key), null, false)
        comp.setFallbackColor(ChatColors.RED)
        return comp
    }
}
