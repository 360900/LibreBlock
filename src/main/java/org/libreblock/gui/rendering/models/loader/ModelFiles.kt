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

package org.libreblock.gui.rendering.models.loader

import com.fasterxml.jackson.core.JsonParser
import com.fasterxml.jackson.core.JsonToken
import com.fasterxml.jackson.databind.exc.MismatchedInputException
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.json.JsonObject
import org.libreblock.gui.rendering.models.block.element.ModelElement
import org.libreblock.gui.rendering.models.block.element.PackedElements
import org.libreblock.util.json.Jackson
import java.io.InputStream

/** The elements of a model file, or why they can not be read. */
class ModelElements private constructor(private val elements: List<ModelElement>, private val error: Exception?) {
    fun get(): List<ModelElement> = if (error != null) throw error else elements

    fun count(budget: ModelBudget) = budget.add(elements)

    companion object {
        /** Reads the array [parser] is at, one element at a time: the tree of a large model takes ten times the memory of its elements. */
        internal fun read(parser: JsonParser): ModelElements {
            val elements = ArrayList<ModelElement>()
            var packed: PackedElements.Builder? = null
            val names = HashMap<String, String>()
            var error: Exception? = null
            while (parser.nextToken() != JsonToken.END_ARRAY) {
                val entry = ModelFiles.VALUE.readValue<Any?>(parser)
                if (error != null) continue
                try {
                    val element = ModelElement.deserialize(entry.unsafeCast<JsonObject>(), names) ?: continue
                    packed?.add(element) ?: elements.add(element)
                    if (elements.size == PackedElements.LARGE && packed == null) {
                        packed = PackedElements.Builder().also { elements.forEach(it::add) }
                        elements.clear()
                    }
                } catch (caught: Exception) {
                    error = caught
                }
            }
            if (error != null) return ModelElements(emptyList(), error)
            elements.trimToSize()
            return ModelElements(packed?.build() ?: elements, null)
        }
    }
}

/** Reads model files; `elements` holds [ModelElements] instead of the parsed json. */
object ModelFiles {
    const val ELEMENTS = "elements"
    internal val VALUE = Jackson.MAPPER.readerFor(Any::class.java)

    fun read(stream: InputStream): JsonObject = stream.use { input ->
        Jackson.MAPPER.factory.createParser(input).use { parser ->
            if (parser.nextToken() != JsonToken.START_OBJECT) throw MismatchedInputException.from(parser, Map::class.java, "A model has to be a json object")
            val data = HashMap<String, Any?>()
            while (true) {
                val name = parser.nextFieldName() ?: break
                val token = parser.nextToken()
                data[name] = if (name == ELEMENTS && token == JsonToken.START_ARRAY) ModelElements.read(parser) else VALUE.readValue<Any?>(parser)
            }
            data.unsafeCast()
        }
    }
}
