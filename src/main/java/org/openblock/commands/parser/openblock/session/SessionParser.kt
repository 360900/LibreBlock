/*
 * OpenBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.openblock.commands.parser.openblock.session

import org.openblock.commands.errors.ExpectedArgumentError
import org.openblock.commands.parser.brigadier._int.IntParser.Companion.readInt
import org.openblock.commands.parser.factory.ArgumentParserFactory
import org.openblock.commands.parser.openblock.session.identifier.SessionId
import org.openblock.commands.parser.openblock.session.selector.properties.SessionTargetProperties
import org.openblock.commands.parser.selector.AbstractTarget
import org.openblock.commands.parser.selector.SelectorParser
import org.openblock.commands.util.CommandReader
import org.openblock.data.registries.identified.Namespaces.openblock
import org.openblock.protocol.network.session.play.PlaySession
import org.openblock.protocol.protocol.buffers.play.PlayInByteBuffer

object SessionParser : SelectorParser<PlaySession>(), ArgumentParserFactory<SessionParser> {
    override val identifier = openblock("session")
    override val properties get() = SessionTargetProperties

    override fun parseId(reader: CommandReader): AbstractTarget<PlaySession> {
        val result = reader.readResult { reader.readInt() }
        if (result.result == null) {
            throw ExpectedArgumentError(reader)
        }
        return SessionId(result.result)
    }

    override fun read(buffer: PlayInByteBuffer): SessionParser = this
}
