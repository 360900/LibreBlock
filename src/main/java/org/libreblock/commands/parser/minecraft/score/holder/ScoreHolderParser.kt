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

package org.libreblock.commands.parser.minecraft.score.holder

import org.libreblock.commands.parser.ArgumentParser
import org.libreblock.commands.parser.factory.ArgumentParserFactory
import org.libreblock.commands.parser.minecraft.target.TargetParser
import org.libreblock.commands.parser.minecraft.target.TargetSelectors
import org.libreblock.commands.parser.minecraft.target.targets.CommandEntityTarget
import org.libreblock.commands.parser.minecraft.target.targets.selector.SelectorEntityTarget
import org.libreblock.commands.parser.minecraft.target.targets.selector.properties.LimitProperty
import org.libreblock.commands.suggestion.Suggestion
import org.libreblock.commands.util.CommandReader
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer

sealed interface ScoreHolder {
    data class Named(val name: String) : ScoreHolder
    data class Selected(val target: CommandEntityTarget) : ScoreHolder
    data object All : ScoreHolder
}

class ScoreHolderParser(
    val allowMultiple: Boolean = false,
) : ArgumentParser<ScoreHolder> {
    override val examples: List<Any> = listOf("Bixilon", "@s", "*")

    override fun parse(reader: CommandReader): ScoreHolder {
        if (!reader.canPeek()) {
            throw ScoreHolderParseError(reader, reader.readResult { null })
        }
        if (reader.peek() == '@'.code) {
            val target = TargetParser(single = !allowMultiple).parse(reader)
            if (!allowMultiple && target is SelectorEntityTarget && !target.isSingle()) {
                throw ScoreHolderParseError(reader, reader.readResult { null })
            }
            return ScoreHolder.Selected(target)
        }
        val result = reader.readResult { reader.readString() }
        val name = result.result ?: throw ScoreHolderParseError(reader, result)
        if (name == "*") {
            if (!allowMultiple) {
                throw ScoreHolderParseError(reader, result)
            }
            return ScoreHolder.All
        }
        return ScoreHolder.Named(name)
    }

    override fun getSuggestions(reader: CommandReader): List<Suggestion> = emptyList()

    private fun SelectorEntityTarget.isSingle(): Boolean {
        if (selector in SINGLE_SELECTORS) {
            return true
        }
        return (properties[LimitProperty.name] as? LimitProperty)?.limit == 1
    }

    companion object : ArgumentParserFactory<ScoreHolderParser> {
        private val SINGLE_SELECTORS = setOf(TargetSelectors.NEAREST, TargetSelectors.RANDOM, TargetSelectors.SELF)
        override val identifier = minecraft("score_holder")

        override fun read(buffer: PlayInByteBuffer): ScoreHolderParser {
            val allowMultiple = buffer.readUnsignedByte() != 0
            return ScoreHolderParser(allowMultiple)
        }
    }
}
