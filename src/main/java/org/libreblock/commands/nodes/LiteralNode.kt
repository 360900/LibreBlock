/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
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

import de.bixilon.kutil.cast.CastUtil.nullCast
import org.libreblock.commands.errors.literal.ExpectedLiteralArgument
import org.libreblock.commands.errors.literal.InvalidLiteralArgumentError
import org.libreblock.commands.nodes.builder.CommandNodeBuilder
import org.libreblock.commands.stack.CommandExecutor
import org.libreblock.commands.stack.CommandStack
import org.libreblock.commands.suggestion.Suggestion
import org.libreblock.commands.suggestion.types.SuggestionType
import org.libreblock.commands.suggestion.util.SuggestionUtil
import org.libreblock.commands.util.CommandReader

class LiteralNode : ExecutableNode {
    private val suggestions = listOf(name, *aliases.toTypedArray())
    var suggestAliases = true

    constructor(
        name: String,
        aliases: Set<String> = setOf(),
        suggestion: SuggestionType? = null,
        executable: Boolean = false,
        redirect: CommandNode? = null,
    ) : super(name, aliases, suggestion, false, null, executable, redirect)


    constructor(name: String, aliases: Set<String> = setOf(), allowArguments: Boolean = true, executor: CommandExecutor) : super(name, aliases, allowArguments = allowArguments, executor = executor, executable = true)

    constructor(builder: CommandNodeBuilder) : this(builder.name ?: throw NullPointerException("No name in builder!"), setOf(), builder.suggestionType, builder.executable)

    override fun addChild(vararg node: CommandNode): LiteralNode {
        super.addChild(*node)
        return this
    }

    private fun pushLiteralName(reader: CommandReader, stack: CommandStack): String {
        val literalName = reader.readUnquotedString() ?: throw ExpectedLiteralArgument(reader)
        if (literalName != name && literalName !in aliases) {
            throw InvalidLiteralArgumentError(reader, literalName)
        }
        stack.push(redirect?.nullCast<NamedNode>() ?: this, name)
        return name
    }


    override fun execute(reader: CommandReader, stack: CommandStack) {
        pushLiteralName(reader, stack)
        return super.execute(reader, stack)
    }

    override fun getSuggestions(reader: CommandReader, stack: CommandStack): Collection<Suggestion> {
        val pointer = reader.pointer
        val literalName = reader.readUnquotedString()

        if (literalName == name || literalName in aliases) {
            stack.push(this, name)
            return super.getSuggestions(reader, stack)
        }
        // Match first so a hidden alias prefix returns no candidates instead of an invalid literal error.
        val matches = SuggestionUtil.suggest(suggestions, pointer, literalName, true) ?: throw InvalidLiteralArgumentError(reader, literalName ?: "")
        return if (suggestAliases) matches else matches.filter { it.text == name }
    }
}
