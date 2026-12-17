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

package org.libreblock.protocol.protocol.buffers.codec

import org.libreblock.data.dialog.DialogCodec
import org.libreblock.data.registries.identified.ResourceLocationUtil

/** The canonical data form of a text component; plain text with no style and no siblings is a string node. */
object TextDataForm {

    fun of(value: Any?): Any? {
        if (value is String) return value
        if (value is List<*>) {
            require(value.isNotEmpty()) { "Empty text component list" }
            if (value.size == 1) return of(value[0])
            val head = LinkedHashMap<Any?, Any?>(of(value[0]).let { if (it is String) mapOf("text" to it) else it as Map<*, *> })
            head["extra"] = (head["extra"] as List<*>?).orEmpty() + value.drop(1)
            return of(head)
        }
        val map = value as Map<*, *>
        val content = content(map)
        val extra = map["extra"] as List<*>?
        require(extra == null || extra.isNotEmpty()) { "Empty extra" }
        val style = style(map)
        if (content is Plain && style.isEmpty() && extra.isNullOrEmpty()) return content.text
        val out = linkedMapOf<String, Any?>()
        out.putAll(content.fields)
        if (!extra.isNullOrEmpty()) out["extra"] = extra.map { of(it) }
        out.putAll(style)
        return out
    }

    private sealed interface Content {
        val fields: Map<String, Any?>
    }

    private data class Plain(val text: String) : Content {
        override val fields: Map<String, Any?> get() = mapOf("text" to text)
    }

    private fun content(map: Map<*, *>): Content {
        val type = map["type"] as String?
        return when (type) {
            "text" -> Plain(map["text"] as String)
            "translatable" -> {
                val fields = linkedMapOf<String, Any?>("translate" to map["translate"])
                (map["fallback"] as? String)?.let { fields["fallback"] = it }
                val with = map["with"] as List<*>?
                if (!with.isNullOrEmpty()) fields["with"] = with.map { argument(it) }
                Fields(fields)
            }

            "keybind" -> Fields(mapOf("keybind" to map["keybind"]))
            "score" -> Fields(mapOf("score" to score(map["score"])))
            "selector" -> {
                val fields = linkedMapOf<String, Any?>("selector" to map["selector"])
                (map["separator"] as Any?)?.let { fields["separator"] = of(it) }
                Fields(fields)
            }

            "nbt" -> nbt(map)
            "object" -> objectContent(map)
            null -> when {
                map.containsKey("text") -> Plain(map["text"] as String)
                map.containsKey("translate") -> content(map + ("type" to "translatable"))
                map.containsKey("keybind") -> content(map + ("type" to "keybind"))
                map.containsKey("score") -> content(map + ("type" to "score"))
                map.containsKey("selector") -> content(map + ("type" to "selector"))
                map.containsKey("nbt") -> content(map + ("type" to "nbt"))
                map.containsKey("atlas") || map.containsKey("player") || map.containsKey("sprite") -> content(map + ("type" to "object"))
                else -> Fields(emptyMap())
            }

            else -> throw IllegalArgumentException("Unknown text type $type")
        }
    }

    private data class Fields(override val fields: Map<String, Any?>) : Content

    private fun argument(value: Any?): Any? = when (value) { is Map<*, *> -> of(value); is Boolean -> if (value) 1.toByte() else 0.toByte(); else -> value }

    private fun score(value: Any?): Any? {
        val map = value as Map<*, *>
        return linkedMapOf("name" to map["name"], "objective" to map["objective"])
    }

    private fun nbt(map: Map<*, *>): Content {
        val fields = linkedMapOf<String, Any?>("nbt" to map["nbt"] as String)
        val interpret = map.bool("interpret") ?: false
        val plain = map.bool("plain") ?: false
        require(!(interpret && plain)) { "NBT content both interpreted and plain" }
        if (interpret) fields["interpret"] = true
        if (plain) fields["plain"] = true
        map["separator"]?.let { runCatching { of(it) }.getOrNull() }?.let { fields["separator"] = it }
        val source = when (val name = map["source"]) {
            null -> SOURCES.firstOrNull { map.containsKey(it) } ?: throw IllegalArgumentException("NBT content without a source")
            in SOURCES -> name as String
            else -> throw IllegalArgumentException("Unknown NBT source $name")
        }
        fields[source] = requireNotNull(map[source] as? String) { "NBT content without $source" }
        return Fields(fields)
    }

    private val SOURCES = listOf("entity", "block", "storage")

    private fun objectContent(map: Map<*, *>): Content {
        val fields = linkedMapOf<String, Any?>()
        val form = when (val name = map["object"]) {
            null -> if (map.containsKey("sprite")) "atlas" else "player"
            "atlas", "player" -> name
            else -> throw IllegalArgumentException("Unknown object type $name")
        }
        if (form == "atlas") {
            fields["sprite"] = requireNotNull(map["sprite"] as? String) { "Atlas object without sprite" }
            (map["atlas"] as String?)?.let { if (it != "minecraft:blocks") fields["atlas"] = it }
        } else {
            fields["player"] = requireNotNull(map["player"]) { "Player object without player" }
            if (map.containsKey("hat") && requireNotNull(map.bool("hat")) { "Illegal hat" } == false) fields["hat"] = 0.toByte()
        }
        (map["fallback"] as Any?)?.let { fields["fallback"] = of(it) }
        return Fields(fields)
    }

    private fun color(value: String): String {
        if (value in NAMED_COLORS) return value
        require(value.startsWith("#")) { "Illegal color $value" }
        var text = value.substring(1)
        val negative = text.startsWith("-")
        if (text.startsWith("+") || text.startsWith("-")) text = text.substring(1)
        require(text.isNotEmpty()) { "Illegal color $value" }
        val parsed = text.toIntOrNull(16) ?: throw IllegalArgumentException("Illegal color $value")
        val number = if (negative) -parsed else parsed
        require(number in 0..0xFFFFFF) { "Illegal color $value" }
        return "#%06X".format(number)
    }

    /** A color float list (protocol/item-components): three floats with alpha 1.0, or four. */
    fun color(floats: List<*>): Int {
        require(floats.size == 3 || floats.size == 4) { "Color needs three or four floats" }
        val channels = floats.map { it as Float }
        return color(channels[0], channels[1], channels[2], channels.getOrElse(3) { 1.0f })
    }

    private fun color(red: Float, green: Float, blue: Float, alpha: Float = 1.0f): Int {
        fun channel(value: Float): Int {
            val product = value * 255.0f
            val int = when {
                product.isNaN() -> 0
                product >= Int.MAX_VALUE.toFloat() -> Int.MAX_VALUE
                product <= Int.MIN_VALUE.toFloat() -> Int.MIN_VALUE
                else -> kotlin.math.floor(product).toInt()
            }
            return int and 0xFF
        }
        return (channel(alpha) shl 24) or (channel(red) shl 16) or (channel(green) shl 8) or channel(blue)
    }

    private val NAMED_COLORS = setOf(
        "black", "dark_blue", "dark_green", "dark_aqua", "dark_red", "dark_purple", "gold", "gray", "dark_gray",
        "blue", "green", "aqua", "red", "light_purple", "yellow", "white",
    )

    private fun Map<*, *>.bool(key: String): Boolean? = when (val value = this[key]) {
        null -> null
        is Boolean -> value
        is Number -> value.toDouble() != 0.0
        else -> null
    }

    private fun style(map: Map<*, *>): Map<String, Any?> {
        val out = linkedMapOf<String, Any?>()
        (map["color"] as String?)?.let { out["color"] = color(it) }
        when (val shadow = map["shadow_color"]) {
            null -> {}
            is Int -> out["shadow_color"] = shadow
            is List<*> -> {
                require(shadow.size == 4) { "Shadow color needs four floats" }
                out["shadow_color"] = color(shadow[0] as Float, shadow[1] as Float, shadow[2] as Float, shadow[3] as Float)
            }

            is Byte, is Short, is Long -> out["shadow_color"] = (shadow as Number).toInt()
            else -> throw IllegalArgumentException("Illegal shadow color")
        }
        for (key in listOf("bold", "italic", "underlined", "strikethrough", "obfuscated")) {
            if (map.containsKey(key)) out[key] = requireNotNull(map.bool(key)) { "Illegal $key" }
        }
        (map["click_event"] as Map<*, *>?)?.let { event ->
            val action = event["action"] as String
            when (action) {
                "open_file" -> throw IllegalArgumentException("open_file is never allowed")
                "open_url" -> {
                    val uri = java.net.URI(event["url"] as String)
                    require(uri.scheme != null && uri.scheme.lowercase() in setOf("http", "https")) { "Illegal click url" }
                }

                "run_command", "suggest_command" -> {
                    val command = event["command"] as String
                    require(command.none { it.code == 167 || it.code < 32 || it.code == 127 }) { "Illegal command" }
                }

                "show_dialog" -> {
                    val dialog = requireNotNull(event["dialog"]) { "show_dialog without dialog" }
                    if (dialog is Map<*, *>) DialogCodec.decode(dialog, null, lookup = DialogCodec.ANY, registryAccess = true)
                    else {
                        val id = ResourceLocationUtil.identifier(dialog as? String ?: throw IllegalArgumentException("Invalid dialog $dialog"))
                        require(id.path.isNotEmpty()) { "Invalid dialog $dialog" }
                    }
                }
                "change_page" -> require((event["page"] as Number).toInt() >= 1) { "Illegal page" }
                "copy_to_clipboard" -> event["value"] as String
                "custom" -> event["id"] as String
                else -> throw IllegalArgumentException("Unknown click action $action")
            }
            out["click_event"] = event
        }
        (map["hover_event"] as Map<*, *>?)?.let { event ->
            out["hover_event"] = when (event["action"] as String) {
                "show_text" -> event + ("value" to of(event["value"]))
                "show_item" -> {
                    event["id"] as String
                    event["count"]?.let { require((it as Number).toInt() in 1..99) { "Illegal hover count" } }
                    event
                }

                "show_entity" -> event.also { requireNotNull(event["id"] as String?) { "show_entity without id" }; requireNotNull(event["uuid"]) { "show_entity without uuid" } }
                else -> throw IllegalArgumentException("Unknown hover action ${event["action"]}")
            }
        }
        (map["insertion"] as String?)?.let { out["insertion"] = it }
        (map["font"] as String?)?.let { out["font"] = it }
        return out
    }
}
