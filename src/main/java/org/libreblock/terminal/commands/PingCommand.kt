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

package org.libreblock.terminal.commands

import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.commands.nodes.ArgumentNode
import org.libreblock.commands.nodes.LiteralNode
import org.libreblock.commands.parser.brigadier.string.StringParser
import org.libreblock.protocol.network.session.status.StatusSession
import org.libreblock.protocol.via.ViaTranslation

object PingCommand : Command {
    override var node = LiteralNode("ping")
        .addChild(ArgumentNode("address", StringParser(StringParser.StringModes.QUOTED), allowArguments = true) { stack ->
            val address = stack.get<String>("address")!!
            val version = stack.get<String>("version")?.let { ViaTranslation.version(it) ?: throw CommandException("Unknown version $it") }
            val session = StatusSession(address, version)
            session::status.observe(PingCommand) { if (it == null) return@observe; stack.print.print("Received status of §e$address§r: online=§c${it.usedSlots}§r/§a${it.slots}:\n ${it.motd}") }
            session::error.observe(PingCommand) { if (it != null) stack.print.print("Could not ping $address: ${it.message ?: it}") }
            session.ping()
        }.addChild(ArgumentNode("version", StringParser(StringParser.StringModes.QUOTED), executable = true)))
}
