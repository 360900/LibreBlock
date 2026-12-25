/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.test

import com.fasterxml.jackson.core.JsonToken
import org.libreblock.assets.IntegratedAssets
import org.libreblock.util.json.Jackson
import java.nio.file.Files
import java.nio.file.Path
import java.util.stream.Collectors
import kotlin.io.path.extension
import kotlin.io.path.nameWithoutExtension

/** The bundled language files. There are many large ones: this reads through them and keeps only the texts a test asks for. */
object BundledLanguages {
    val folder: Path = Path.of(IntegratedAssets::class.java.classLoader.getResource("assets_defaults/minecraft/lang")!!.toURI())
    private val files = Files.list(folder).use { files -> files.filter { it.extension == "json" }.toList() }

    /** The texts of every language whose key [wanted] takes, by the code of the language */
    fun texts(wanted: (String) -> Boolean): Map<String, Map<String, String>> = files.parallelStream()
        .map { it.nameWithoutExtension to read(it, wanted) }.collect(Collectors.toList()).sortedBy { it.first }.toMap()

    fun texts(vararg keys: String) = keys.toSet().let { wanted -> texts { it in wanted } }

    private fun read(file: Path, wanted: (String) -> Boolean): Map<String, String> {
        val texts = LinkedHashMap<String, String>()
        Jackson.MAPPER.factory.createParser(file.toFile()).use { parser ->
            check(parser.nextToken() == JsonToken.START_OBJECT) { "No object: $file" }
            while (parser.nextToken() != JsonToken.END_OBJECT) {
                val key = parser.currentName()
                parser.nextToken()
                if (wanted(key)) texts[key] = parser.valueAsString ?: throw IllegalArgumentException("$file: $key is no text")
                parser.skipChildren()
            }
        }
        return texts
    }
}
