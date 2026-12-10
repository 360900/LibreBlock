/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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

import org.libreblock.commands.parser.minecraft.resource.location.InvalidResourceLocationError
import org.libreblock.commands.suggestion.Suggestion
import org.libreblock.commands.suggestion.util.SuggestionUtil
import org.libreblock.commands.util.CommandReader
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.registry.AbstractRegistry
import org.libreblock.tags.TagList

object ResourceParserUtil {

    fun CommandReader.readKey(allowTag: Boolean): Pair<ResourceLocation, Boolean> {
        val tag = allowTag && peek() == '#'.code
        if (tag) {
            read()
        }
        val result = readResult {
            try {
                readResourceLocation()
            } catch (ignored: IllegalArgumentException) {
                null
            }
        }
        val identifier = result.result ?: throw InvalidResourceLocationError(this, result)
        return Pair(identifier, tag)
    }

    fun suggest(registry: AbstractRegistry<*>?, tags: TagList<*>?, reader: CommandReader, allowTag: Boolean): Collection<Suggestion> {
        return try {
            val result = reader.readResult { reader.readUnquotedString() }
            val entries = mutableListOf<Any>()
            if (allowTag && tags != null) {
                for (identifier in tags.identifiers) {
                    entries += "#$identifier"
                }
            }
            if (registry != null) {
                for (entry in registry) {
                    entries += when (entry) {
                        is Identified -> entry.identifier
                        is ResourceLocation -> entry
                        else -> entry.toString()
                    }
                }
            }
            SuggestionUtil.suggest(entries, result, true) ?: emptyList()
        } catch (ignored: Throwable) {
            emptyList()
        }
    }

    fun AbstractRegistry<*>?.getOrNull(identifier: ResourceLocation): Any? {
        if (this == null) {
            return null
        }
        return try {
            get(identifier)
        } catch (ignored: Throwable) {
            null
        }
    }
}
