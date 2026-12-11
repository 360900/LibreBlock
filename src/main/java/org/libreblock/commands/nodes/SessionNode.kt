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

package org.libreblock.commands.nodes

import org.libreblock.commands.errors.ExpectedArgumentError
import org.libreblock.commands.nodes.builder.CommandNodeBuilder
import org.libreblock.commands.stack.CommandStack
import org.libreblock.commands.util.CommandReader

open class SessionNode : RootNode {

    constructor() : super()
    constructor(builder: CommandNodeBuilder) : super(builder)

    override fun execute(reader: CommandReader, stack: CommandStack) {
        val rest = reader.peekRemaining() ?: throw ExpectedArgumentError(reader)

        var thrown: Throwable? = null // throw it after sending ti
        try {
            super.execute(reader, stack)
        } catch (error: Throwable) {
            thrown = error
        }
        stack.session.util.sendCommand("$COMMAND_PREFIX$rest", stack)

        thrown?.let { throw it }
    }

    /** Parses a command (without its prefix) without sending it. */
    fun parse(reader: CommandReader, stack: CommandStack) = super.execute(reader, stack)

    companion object {
        const val COMMAND_PREFIX = '/'
    }
}
