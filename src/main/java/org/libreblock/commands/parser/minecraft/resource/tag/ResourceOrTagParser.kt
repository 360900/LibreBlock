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

package org.libreblock.commands.parser.minecraft.resource.tag

import org.libreblock.commands.parser.ArgumentParser
import org.libreblock.commands.parser.factory.ArgumentParserFactory
import org.libreblock.commands.parser.minecraft.resource.ResourceParserUtil
import org.libreblock.commands.parser.minecraft.resource.ResourceParserUtil.getOrNull
import org.libreblock.commands.parser.minecraft.resource.ResourceParserUtil.readKey
import org.libreblock.commands.parser.minecraft.resource.UnknownResourceError
import org.libreblock.commands.suggestion.Suggestion
import org.libreblock.commands.util.CommandReader
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.registry.AbstractRegistry
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.tags.TagList

data class ResourceOrTag(
    val value: Any,
    val tag: Boolean,
)

class ResourceOrTagParser(
    val registry: AbstractRegistry<*>?,
    val tags: TagList<*>? = null,
) : ArgumentParser<ResourceOrTag> {
    override val examples: List<Any> = listOf("minecraft:overworld", "overworld", "#minecraft:is_overworld")

    override fun parse(reader: CommandReader): ResourceOrTag {
        val result = reader.readResult { reader.readKey(true) }
        val (identifier, tag) = result.result
        if (tag) {
            val value = tags?.get(identifier) ?: throw UnknownTagError(reader, result, identifier)
            return ResourceOrTag(value, true)
        }
        val value = registry.getOrNull(identifier)
        if (registry != null && value == null) {
            throw UnknownResourceError(reader, result, identifier)
        }
        return ResourceOrTag(value ?: identifier, false)
    }

    override fun getSuggestions(reader: CommandReader): Collection<Suggestion> {
        return ResourceParserUtil.suggest(registry, tags, reader, true)
    }


    companion object : ArgumentParserFactory<ResourceOrTagParser> {
        override val identifier = minecraft("resource_or_tag")


        override fun read(buffer: PlayInByteBuffer): ResourceOrTagParser {
            val registryName = buffer.readResourceLocation()
            val registry = buffer.session.registries[registryName]
            val tags = buffer.session.tags[registryName] ?: buffer.session.legacyTags[registryName]
            return ResourceOrTagParser(registry, tags)
        }
    }
}
