/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.terminal.commands.session

import org.libreblock.commands.nodes.ChatNode
import org.libreblock.commands.nodes.LiteralNode
import org.libreblock.commands.stack.CommandStack
import org.libreblock.commands.util.CommandReader
import org.libreblock.terminal.commands.CommandException

object SayCommand : SessionCommand {
    override var node = LiteralNode("say", setOf("chat", "send"))
        .addChild(Message)

    private object Message : ChatNode("message", allowCLI = false) {
        override fun execute(reader: CommandReader, stack: CommandStack) {
            stack.joined
            try {
                super.execute(reader, stack)
            } catch (error: IllegalArgumentException) {
                throw CommandException(error.message ?: error.toString())
            }
        }
    }
}
