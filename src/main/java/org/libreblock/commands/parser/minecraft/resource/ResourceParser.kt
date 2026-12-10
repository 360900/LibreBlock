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

package org.libreblock.commands.parser.minecraft.resource

import org.libreblock.commands.parser.ArgumentParser
import org.libreblock.commands.parser.factory.ArgumentParserFactory
import org.libreblock.commands.parser.minecraft.resource.ResourceParserUtil.getOrNull
import org.libreblock.commands.parser.minecraft.resource.ResourceParserUtil.readKey
import org.libreblock.commands.suggestion.Suggestion
import org.libreblock.commands.util.CommandReader
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.registry.AbstractRegistry
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer

class ResourceParser(
    val type: ResourceLocation,
    val registry: AbstractRegistry<*>? = null,
) : ArgumentParser<Any> {
    override val examples: List<Any> = listOf("minecraft:overworld", "overworld")

    override fun parse(reader: CommandReader): Any {
        val result = reader.readResult { reader.readKey(false) }
        val identifier = result.result.first
        val value = registry.getOrNull(identifier)
        if (registry != null && value == null) {
            throw UnknownResourceError(reader, result, identifier)
        }
        return value ?: identifier
    }

    override fun getSuggestions(reader: CommandReader): Collection<Suggestion> {
        return ResourceParserUtil.suggest(registry, null, reader, false)
    }

    companion object : ArgumentParserFactory<ResourceParser> {
        override val identifier = minecraft("resource")


        override fun read(buffer: PlayInByteBuffer): ResourceParser {
            val type = buffer.readResourceLocation()
            return ResourceParser(type, buffer.session.registries[type])
        }
    }
}
