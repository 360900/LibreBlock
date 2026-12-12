/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.commands

import org.libreblock.commands.arguments.CommandDispatcher
import org.libreblock.commands.arguments.CommandParseContext
import org.libreblock.protocol.network.session.play.PlaySession

/** Checks a clicked run_command against the server's command tree (spec ui/chat statement 36, command/arguments rule 13). */
object CommandCheck {

    enum class Results {
        NO_ISSUES,
        PARSE_ERRORS,
        PERMISSIONS_REQUIRED,
        SIGNATURE_REQUIRED,
        ;
    }

    fun check(dispatcher: CommandDispatcher, command: String, context: CommandParseContext): Results {
        val parse = dispatcher.parse(command, context)
        if (!parse.isValid()) return Results.PARSE_ERRORS
        if (parse.collectMessageArguments(stopAtRootRedirect = true).isNotEmpty()) return Results.SIGNATURE_REQUIRED
        if (!dispatcher.parse(command, context.asRestricted()).isValid()) return Results.PERMISSIONS_REQUIRED
        return Results.NO_ISSUES
    }

    fun check(session: PlaySession, command: String) = check(session.commandDispatcher, command, session.createCommandContext())

    /** Whether [command] parses to a message argument, following redirects to the root (ui/chat statement 26, command/arguments rule 29). */
    fun needsMessages(dispatcher: CommandDispatcher, command: String, context: CommandParseContext): Boolean {
        return dispatcher.parse(command, context).collectMessageArguments(stopAtRootRedirect = false).isNotEmpty()
    }

    fun needsMessages(session: PlaySession, command: String) = needsMessages(session.commandDispatcher, command, session.createCommandContext())
}
