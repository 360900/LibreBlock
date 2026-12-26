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

sealed class CommandNode26(
    val executable: Boolean,
    val restricted: Boolean,
    var redirect: CommandNode26?,
) {
    val children: MutableList<CommandNode26> = mutableListOf()

    fun addChild(node: CommandNode26): CommandNode26 {
        children += node
        return this
    }

    fun canUse(context: CommandParseContext): Boolean =
        !restricted || context.canUseRestricted()

    open val usageText: String get() = ""

    class Root : CommandNode26(executable = false, restricted = false, redirect = null)

    class Literal(
        val name: String,
        executable: Boolean = false,
        restricted: Boolean = false,
        redirect: CommandNode26? = null,
    ) : CommandNode26(executable, restricted, redirect) {
        override val usageText: String get() = name
    }

    class Argument(
        val name: String,
        val type: CommandArgumentType<*>,
        executable: Boolean = false,
        restricted: Boolean = false,
        redirect: CommandNode26? = null,
        val customSuggestion: CustomSuggestionSpec? = null,
    ) : CommandNode26(executable, restricted, redirect) {
        override val usageText: String get() = "<$name>"
    }
}

data class ParsedNode(
    val node: CommandNode26,
    val start: Int,
    val end: Int,
)

data class ParsedArgument(
    val node: CommandNode26.Argument,
    val value: Any?,
    val raw: String,
    val start: Int,
    val end: Int,
)

data class CommandContextFrame(
    val rootNode: CommandNode26,
    val start: Int,
    val end: Int,
    val nodes: List<ParsedNode>,
    val arguments: Map<String, ParsedArgument>,
    val command: Boolean,
    val child: CommandContextFrame? = null,
) {
    val isRangeEmpty: Boolean get() = start == end

    fun lastChild(): CommandContextFrame {
        var current = this
        while (true) {
            val next = current.child ?: return current
            current = next
        }
    }
}

data class CommandParseResult(
    val treeRoot: CommandNode26.Root,
    val context: CommandContextFrame,
    val reader: BrigadierReader,
    val exceptions: Map<CommandNode26, CommandSyntaxError>,
) {
    fun lastContext(): CommandContextFrame = context.lastChild()

    /** Rule 11: no unread text, no per-node errors, last node carries a command. */
    fun isValid(): Boolean = !reader.canRead() && exceptions.isEmpty() && lastContext().command

    /** Rules 12 & 29: collect parsed message arguments along the context chain. */
    fun collectMessageArguments(stopAtRootRedirect: Boolean): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        var frame: CommandContextFrame? = context
        var isFirst = true
        while (frame != null) {
            if (!isFirst && stopAtRootRedirect && frame.rootNode === treeRoot) break
            for ((name, arg) in frame.arguments) {
                if (arg.node.type.isSignedMessage) {
                    result += name to arg.raw
                }
            }
            frame = frame.child
            isFirst = false
        }
        return result
    }
}

class CommandDispatcher(
    val root: CommandNode26.Root = CommandNode26.Root(),
) {
    fun parse(input: String, context: CommandParseContext, startCursor: Int = 0): CommandParseResult {
        val reader = BrigadierReader(input, startCursor)
        val initial = ContextBuilder(root, startCursor)
        return parseNodes(root, reader, initial, context)
    }

    private class ContextBuilder(
        val rootNode: CommandNode26,
        val start: Int,
    ) {
        var end: Int = start
        val nodes = mutableListOf<ParsedNode>()
        val arguments = linkedMapOf<String, ParsedArgument>()
        var command: Boolean = false
        var child: ContextBuilder? = null

        fun copy(): ContextBuilder {
            val c = ContextBuilder(rootNode, start)
            c.end = end
            c.nodes.addAll(nodes)
            c.arguments.putAll(arguments)
            c.command = command
            c.child = child?.copy()
            return c
        }

        fun build(): CommandContextFrame = CommandContextFrame(
            rootNode = rootNode,
            start = start,
            end = end,
            nodes = nodes.toList(),
            arguments = arguments.toMap(),
            command = command,
            child = child?.build(),
        )
    }

    private fun parseNodes(
        node: CommandNode26,
        originalReader: BrigadierReader,
        contextSoFar: ContextBuilder,
        source: CommandParseContext,
    ): CommandParseResult {
        var errors: MutableMap<CommandNode26, CommandSyntaxError>? = null
        var potentials: MutableList<CommandParseResult>? = null
        val cursor = originalReader.cursor

        for (child in relevantNodes(node, originalReader)) {
            if (!child.canUse(source)) continue
            val context = contextSoFar.copy()
            val reader = originalReader.copy()
            try {
                try {
                    parseChild(child, reader, context, source)
                } catch (e: CommandSyntaxError) {
                    throw e
                } catch (e: RuntimeException) {
                    throw CommandSyntaxError.at(reader, "command.exception", e.message ?: e::class.java.simpleName)
                }
                if (reader.canRead() && reader.peek() != ' ') {
                    throw CommandSyntaxError.at(reader, "command.expected.separator")
                }
            } catch (ex: CommandSyntaxError) {
                if (errors == null) errors = linkedMapOf()
                errors[child] = ex
                reader.cursor = cursor
                continue
            }

            context.command = child.executable
            if (reader.canRead(if (child.redirect == null) 2 else 1)) {
                reader.skip()
                val redirect = child.redirect
                if (redirect != null) {
                    val childContext = ContextBuilder(redirect, reader.cursor)
                    val parse = parseNodes(redirect, reader, childContext, source)
                    context.child = childContext
                    val attached = attachChild(context.build(), parse.context)
                    return CommandParseResult(root, attached, parse.reader, parse.exceptions)
                } else {
                    val parse = parseNodes(child, reader, context, source)
                    if (potentials == null) potentials = mutableListOf()
                    potentials += parse
                }
            } else {
                if (potentials == null) potentials = mutableListOf()
                potentials += CommandParseResult(root, context.build(), reader, emptyMap())
            }
        }

        if (potentials != null) {
            if (potentials.size > 1) {
                potentials.sortWith { a, b ->
                    when {
                        !a.reader.canRead() && b.reader.canRead() -> -1
                        a.reader.canRead() && !b.reader.canRead() -> 1
                        a.exceptions.isEmpty() && b.exceptions.isNotEmpty() -> -1
                        a.exceptions.isNotEmpty() && b.exceptions.isEmpty() -> 1
                        else -> 0
                    }
                }
            }
            return potentials[0]
        }

        return CommandParseResult(root, contextSoFar.build(), originalReader, errors ?: emptyMap())
    }

    private fun attachChild(parent: CommandContextFrame, child: CommandContextFrame): CommandContextFrame =
        parent.copy(child = child)

    private fun relevantNodes(node: CommandNode26, reader: BrigadierReader): List<CommandNode26> {
        val literals = mutableListOf<CommandNode26.Literal>()
        val arguments = mutableListOf<CommandNode26.Argument>()
        for (child in node.children) {
            when (child) {
                is CommandNode26.Literal -> literals += child
                is CommandNode26.Argument -> arguments += child
                is CommandNode26.Root -> Unit
            }
        }
        if (literals.isNotEmpty()) {
            val cursor = reader.cursor
            while (reader.canRead() && reader.peek() != ' ') {
                reader.skip()
            }
            val text = reader.input.substring(cursor, reader.cursor)
            reader.cursor = cursor
            literals.firstOrNull { it.name == text }?.let { return listOf(it) }
        }
        return arguments
    }

    private fun parseChild(
        child: CommandNode26,
        reader: BrigadierReader,
        context: ContextBuilder,
        source: CommandParseContext,
    ) {
        val start = reader.cursor
        when (child) {
            is CommandNode26.Literal -> {
                val end = parseLiteral(child.name, reader)
                if (end < 0) {
                    throw CommandSyntaxError.at(reader, "argument.literal.incorrect", child.name)
                }
                context.nodes += ParsedNode(child, start, end)
                context.end = end
            }

            is CommandNode26.Argument -> {
                val value = child.type.parse(reader, source)
                val end = reader.cursor
                val raw = reader.input.substring(start, end)
                context.arguments[child.name] = ParsedArgument(child, value, raw, start, end)
                context.nodes += ParsedNode(child, start, end)
                context.end = end
            }

            is CommandNode26.Root -> Unit
        }
    }

    private fun parseLiteral(literal: String, reader: BrigadierReader): Int {
        val start = reader.cursor
        if (reader.canRead(literal.length)) {
            val end = start + literal.length
            if (reader.input.substring(start, end) == literal) {
                reader.cursor = end
                if (!reader.canRead() || reader.peek() == ' ') {
                    return end
                }
                reader.cursor = start
            }
        }
        return -1
    }

    fun getSmartUsage(node: CommandNode26, source: CommandParseContext): Map<CommandNode26, String> {
        val result = linkedMapOf<CommandNode26, String>()
        val optional = node.executable
        for (child in node.children) {
            if (!child.canUse(source)) continue
            val usage = getSmartUsage(child, source, optional, deep = false)
            if (usage != null) {
                result[child] = usage
            }
        }
        return result
    }

    private fun getSmartUsage(
        node: CommandNode26,
        source: CommandParseContext,
        optional: Boolean,
        deep: Boolean,
    ): String? {
        if (!node.canUse(source)) return null
        val self = if (optional) "[${node.usageText}]" else node.usageText
        val childOptional = node.executable
        val open = if (childOptional) "[" else "("
        val close = if (childOptional) "]" else ")"
        if (!deep) {
            val redirect = node.redirect
            if (redirect != null) {
                val redirectText = if (redirect === root) "..." else "-> ${redirect.usageText}"
                return if (self.isEmpty()) redirectText else "$self $redirectText"
            }
            val usableChildren = node.children.filter { it.canUse(source) }
            if (usableChildren.size == 1) {
                val childUsage = getSmartUsage(usableChildren[0], source, childOptional, deep = true)
                if (childUsage != null) {
                    return "$self $childUsage"
                }
            } else if (usableChildren.size > 1) {
                val childUsages = linkedSetOf<String>()
                for (child in usableChildren) {
                    val u = getSmartUsage(child, source, childOptional, deep = true)
                    if (u != null) childUsages += u
                }
                if (childUsages.size == 1) {
                    val only = childUsages.first()
                    return "$self ${if (childOptional) "[$only]" else only}"
                } else if (childUsages.size > 1) {
                    return "$self $open${usableChildren.joinToString("|") { it.usageText }}$close"
                }
            }
        }
        return self
    }

    fun getCompletionSuggestions(
        parse: CommandParseResult,
        cursor: Int,
        source: CommandParseContext,
    ): CompletionResult {
        val input = parse.reader.input
        val truncatedInput = input.substring(0, minOf(cursor, input.length))
        val target = findSuggestionContext(parse.context, cursor)
        val parent = target.parent
        val start = minOf(target.startPos, cursor)
        val truncatedLower = truncatedInput.lowercase()

        val merged = mutableListOf<SuggestionResult.Local>()
        var askServer = false
        for (node in parent.children) {
            if (!node.canUse(source)) continue
            val collector = SuggestionCollector(truncatedInput, start)
            val result = when (node) {
                is CommandNode26.Literal -> {
                    if (SuggestionMatcher.matchesSplitPoint(node.name, truncatedLower.substring(start))) {
                        collector.suggest(node.name)
                    }
                    collector.build()
                }

                is CommandNode26.Argument -> {
                    val custom = node.customSuggestion
                    if (custom != null) {
                        CustomSuggestions.suggest(custom, source, collector)
                    } else {
                        node.type.listSuggestions(source, collector)
                    }
                }

                is CommandNode26.Root -> SuggestionResult.EMPTY
            }
            when (result) {
                is SuggestionResult.AskServer -> askServer = true
                is SuggestionResult.Local -> if (result.items.isNotEmpty()) merged += result.copy(items = result.items.sortedWith(ORDER))
            }
        }
        return CompletionResult(mergeSuggestions(truncatedInput, merged), askServer)
    }

    data class CompletionResult(val local: SuggestionResult.Local, val askServer: Boolean)

    data class SuggestionContext(val parent: CommandNode26, val startPos: Int)

    fun findSuggestionContext(rootFrame: CommandContextFrame, cursor: Int): SuggestionContext {
        var frame = rootFrame
        while (true) {
            val next = frame.child ?: break
            if (next.start > cursor) break
            frame = next
        }
        if (frame.start > cursor) {
            throw IllegalStateException("Can't find node before cursor")
        }
        if (frame.end < cursor) {
            val lastNode = frame.nodes.lastOrNull()
            return if (lastNode != null) {
                val target = lastNode.node.redirect ?: lastNode.node
                SuggestionContext(target, frame.end + 1)
            } else {
                SuggestionContext(frame.rootNode, frame.start)
            }
        }
        var prev: CommandNode26 = frame.rootNode
        for (parsed in frame.nodes) {
            if (parsed.start <= cursor && cursor <= parsed.end) {
                return SuggestionContext(prev, parsed.start)
            }
            prev = parsed.node
        }
        return SuggestionContext(prev, frame.start)
    }

    companion object {
        /** Stable: "b" stays before "B" */
        private val ORDER = Comparator<SuggestionItem> { a, b -> if (a.number != null && b.number != null) a.number.compareTo(b.number) else a.text.lowercase().compareTo(b.text.lowercase()) }

        fun mergeSuggestions(command: String, results: List<SuggestionResult.Local>): SuggestionResult.Local {
            if (results.isEmpty()) return SuggestionResult.EMPTY
            if (results.size == 1) return results[0]

            val minStart = results.minOf { it.start }
            val maxEnd = results.maxOf { it.end }
            val merged = linkedMapOf<String, SuggestionItem>()
            for (result in results) {
                for (item in result.items) {
                    val expanded = expand(command, item, minStart, maxEnd)
                    merged.putIfAbsent(expanded.text, expanded)
                }
            }
            val sorted = merged.values.sortedWith(ORDER)
            return SuggestionResult.Local(minStart, maxEnd, sorted)
        }

        private fun expand(command: String, item: SuggestionItem, start: Int, end: Int): SuggestionItem {
            if (item.start == start && item.end == end) return item
            val out = StringBuilder()
            if (start < item.start) out.append(command, start, item.start)
            out.append(item.text)
            if (item.end < end) out.append(command, item.end, end)
            return SuggestionItem(start, end, out.toString(), item.tooltip, item.number)
        }
    }
}
