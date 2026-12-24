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
import org.libreblock.commands.stack.CommandExecutor
import org.libreblock.commands.stack.CommandStack
import org.libreblock.commands.suggestion.Suggestion
import org.libreblock.commands.suggestion.types.SuggestionType
import org.libreblock.commands.util.CommandReader
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.TextFormattable
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.terminal.commands.CommandException

abstract class ExecutableNode(
    name: String,
    aliases: Set<String> = setOf(),
    val suggestion: SuggestionType? = null,
    var allowArguments: Boolean = true,
    var executor: CommandExecutor? = null,
    executable: Boolean = executor != null,
    redirect: CommandNode? = null,
) : NamedNode(name, aliases, executable, redirect) {

    protected fun execute(stack: CommandStack) {
        try {
            executor?.invoke(stack)
        } catch (exception: CommandException) {
            val message = exception.nullCast<TextFormattable>()?.toText() ?: exception.message
            if (message != null) {
                val component = ChatComponent.of(message)
                component.setFallbackColor(ChatColors.RED)
                stack.print.print(BaseComponent(TextComponent("[ERROR] ").bold().color(ChatColors.RED), component))
            }
        } catch (exception: Throwable) {
            exception.printStackTrace()
        }
    }

    override fun execute(reader: CommandReader, stack: CommandStack) {
        if (!reader.canPeek()) {
            // empty string
            if (executable) {
                return execute(stack)
            } else {
                checkForDeadEnd(reader)
            }
        }
        super.execute(reader, stack)
    }

    override fun getSuggestions(reader: CommandReader, stack: CommandStack): Collection<Suggestion> {
        if (!reader.canPeek()) {
            // empty string
            if (executable) {
                return emptyList()
            } else {
                checkForDeadEnd(reader)
            }
        }
        return super.getSuggestions(reader, stack)
    }

    override fun executeChild(child: CommandNode, reader: CommandReader, stack: CommandStack) {
        super.executeChild(child, reader, stack)
        if (allowArguments && (child as? ExecutableNode)?.executor == null) { // the arguments belong to this command; a sub command has done its own work
            execute(stack)
        }
    }
}
