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

package org.libreblock.commands.parser.libreblock.session.selector.properties

import org.libreblock.commands.errors.ExpectedArgumentError
import org.libreblock.commands.parser.libreblock.enums.EnumParser
import org.libreblock.commands.parser.selector.TargetProperty
import org.libreblock.commands.parser.selector.TargetPropertyFactory
import org.libreblock.commands.util.CommandReader
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates

class StateProperty(
    val state: PlaySessionStates,
    val negated: Boolean,
) : TargetProperty<PlaySession> {

    override fun passes(value: PlaySession): Boolean {
        val state = value.state
        if (negated) {
            return state != this.state
        }
        return state == this.state
    }

    companion object : TargetPropertyFactory<PlaySession> {
        private val parser = EnumParser(PlaySessionStates)
        override val name: String = "state"

        override fun read(reader: CommandReader): StateProperty {
            val (word, negated) = reader.readNegateable { parser.parse(reader) } ?: throw ExpectedArgumentError(reader)
            return StateProperty(word, negated)
        }
    }
}
