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

import org.libreblock.commands.nodes.SessionNode
import org.libreblock.commands.stack.CommandStack
import org.libreblock.commands.util.CommandReader
import org.libreblock.protocol.network.session.play.PlaySession

/** Checks a run_command click against the server's command tree (spec ui/chat statement 36). */
object CommandCheck {

    enum class Results {
        NO_ISSUES,
        PARSE_ERRORS,
        PERMISSIONS_REQUIRED,
        SIGNATURE_REQUIRED,
        ;
    }

    fun parse(root: SessionNode, command: String, session: PlaySession?, restrictedUsable: Boolean): CommandStack? {
        val stack = CommandStack(session).apply { this.restrictedUsable = restrictedUsable }
        return try {
            root.parse(CommandReader(command), stack)
            stack
        } catch (error: Throwable) {
            null
        }
    }

    fun check(root: SessionNode?, command: String, session: PlaySession? = null): Results {
        root ?: return Results.PARSE_ERRORS
        val stack = parse(root, command, session, true) ?: return Results.PARSE_ERRORS
        if (stack.signed(false)) return Results.SIGNATURE_REQUIRED
        if (parse(root, command, session, false) == null) return Results.PERMISSIONS_REQUIRED
        return Results.NO_ISSUES
    }

    /** Whether [command] parses to a message argument, following redirects to the root (statement 26). */
    fun needsMessages(root: SessionNode?, command: String, session: PlaySession? = null): Boolean {
        return parse(root ?: return false, command, session, true)?.signed(true) == true
    }
}
