/*
 * LibreBlock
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

package org.libreblock.commands.parser.libreblock.session

import org.libreblock.commands.errors.ExpectedArgumentError
import org.libreblock.commands.parser.brigadier._int.IntParser.Companion.readInt
import org.libreblock.commands.parser.factory.ArgumentParserFactory
import org.libreblock.commands.parser.libreblock.session.identifier.SessionId
import org.libreblock.commands.parser.libreblock.session.selector.properties.SessionTargetProperties
import org.libreblock.commands.parser.selector.AbstractTarget
import org.libreblock.commands.parser.selector.SelectorParser
import org.libreblock.commands.util.CommandReader
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer

object SessionParser : SelectorParser<PlaySession>(), ArgumentParserFactory<SessionParser> {
    override val identifier = libreblock("session")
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
