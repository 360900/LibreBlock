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

package org.libreblock.datafixer.stack

import com.fasterxml.jackson.databind.SerializationFeature
import org.libreblock.util.json.Jackson
import java.net.URI
import java.net.URISyntaxException

/** Text components: JSON strings until 4290, structured data after it, with the event format of 4292. */
internal object TextFixer {
    const val STRUCTURED = 4290
    const val EVENTS = 4292
    private const val LEGACY_HOVER = "Legacy hoverEvent: "
    private val FLAGS = listOf("bold", "italic", "underlined", "strikethrough", "obfuscated")
    private val SORTED = Jackson.STRICT.copy().configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true)

    private fun json(text: String): Any? = try {
        mutable(Jackson.MAPPER_LENIENT.readValue(text, Any::class.java))
    } catch (_: Exception) {
        null
    }

    /** The translation key of a text stored as JSON. */
    fun translate(json: Any?) = (json as? String)?.let { json(it) }.compound?.get("translate") as? String

    fun parse(text: String): Any = json(text) ?: text

    fun fix(version: Int, text: MutableNbt) = when (version) {
        4291 -> style(text)
        EVENTS -> events(text)
        else -> Unit
    }

    private fun style(text: MutableNbt) {
        text["hoverEvent"].compound?.let { event ->
            if ("value" !in event) return@let
            if (event["action"] == "show_text") return@let event.rename("value", "contents")
            text["hoverEvent"] = linkedMapOf<String, Any>("action" to "show_text", "contents" to LEGACY_HOVER + SORTED.writeValueAsString(event))
        }
        for (flag in FLAGS) (text[flag] as? String)?.let { text[flag] = it.equals("true", ignoreCase = true) }
    }

    private fun events(text: MutableNbt) {
        text.remove("hoverEvent").compound?.let { text["hover_event"] = hover(it) }
        text.remove("clickEvent").compound?.let { event -> click(event)?.let { text["click_event"] = it } }
    }

    private fun hover(event: MutableNbt): MutableNbt {
        val action = event["action"]
        if (action == "show_text") return event.apply { rename("contents", "value") }
        if (action != "show_item" && action != "show_entity") return event
        val contents = event.remove("contents") ?: return event
        if (contents is String && action == "show_item") return event.apply { this["id"] = contents; this["count"] = 1 }
        val compound = contents.compound ?: return event
        if (action == "show_entity") compound.renameAll("id" to "uuid", "type" to "id")
        event += compound
        return event
    }

    /** Null when the new format does not allow the event. */
    private fun click(event: MutableNbt): MutableNbt? {
        val value = event["value"]
        when (event["action"]) {
            "open_url" -> if (web(value)) event.rename("value", "url") else return null
            "open_file" -> event.rename("value", "path")
            "run_command", "suggest_command" -> {
                if (value !is String || value.any { it == '\u00A7' || it < ' ' || it == '\u007F' }) return null
                event.rename("value", "command")
            }

            "change_page" -> {
                val page = (value as? Number)?.toInt() ?: (value as? String)?.toIntOrNull() ?: return null
                event -= "value"
                event["page"] = maxOf(page, 1)
            }
        }
        return event
    }

    private fun web(value: Any?): Boolean {
        val scheme = try {
            URI(value as? String ?: return false).scheme
        } catch (_: URISyntaxException) {
            null
        }
        return scheme?.lowercase() == "http" || scheme?.lowercase() == "https"
    }
}
