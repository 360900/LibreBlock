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

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.text.TextComponentDecoder
import java.util.UUID

/** The canonical data form of a text component; plain text with no style and no siblings is a string node. */
object TextDataForm {

    /**
     * Reads a stored text component into its canonical data form: decoded as the codec decodes it, with [registries] and each implicit content
     * tried in turn (an explicit `type` is not), then canonicalized as by [of].
     */
    fun read(value: Any?, registries: Registries? = null, registryAccess: Boolean = true, check: Boolean = true): Any? =
        of(TextComponentDecoder.decode(value, registryAccess, registries), registries, registryAccess, check)

    /**
     * Without [registryAccess], a registry-bound reference inside a show_item component patch fails, as in a context-free decode. Without [check],
     * profile property lists are not checked against their limits: the value was already read and is only canonicalized again. With it, the
     * property list a player object writes is checked when it is read back, so a property map that was read fails on re-encode and hash.
     */
    fun of(value: Any?, registries: Registries? = null, registryAccess: Boolean = true, check: Boolean = true): Any? {
        if (value is String) return value
        if (value is List<*>) {
            require(value.isNotEmpty()) { "Empty text component list" }
            if (value.size == 1) return of(value[0], registries, registryAccess, check)
            val head = LinkedHashMap<Any?, Any?>(of(value[0], registries, registryAccess, check).let { if (it is String) mapOf("text" to it) else it as Map<*, *> })
            head["extra"] = (head["extra"] as List<*>?).orEmpty() + value.drop(1)
            return of(head, registries, registryAccess, check)
        }
        val map = value as Map<*, *>
        val content = content(map, registries, registryAccess, check)
        val extra = map["extra"] as List<*>?
        require(extra == null || extra.isNotEmpty()) { "Empty extra" }
        val style = style(map, registries, registryAccess, check)
        if (content is Plain && style.isEmpty() && extra.isNullOrEmpty()) return content.text
        val out = linkedMapOf<String, Any?>()
        out.putAll(content.fields)
        if (!extra.isNullOrEmpty()) out["extra"] = extra.map { of(it, registries, registryAccess, check) }
        out.putAll(style)
        return out
    }

    private sealed interface Content {
        val fields: Map<String, Any?>
    }

    private data class Plain(val text: String) : Content {
        override val fields: Map<String, Any?> get() = mapOf("text" to text)
    }

    private fun content(map: Map<*, *>, registries: Registries?, registryAccess: Boolean, check: Boolean): Content {
        val type = map["type"] as String?
        return when (type) {
            "text" -> Plain(requireString(map["text"], "text"))
            "translatable" -> {
                val fields = linkedMapOf<String, Any?>("translate" to requireString(map["translate"], "translate"))
                (map["fallback"] as? String)?.let { fields["fallback"] = it }
                map["with"]?.let { raw ->
                    require(raw is List<*>) { "Invalid translatable arguments: $raw" }
                    if (raw.isNotEmpty()) fields["with"] = raw.map { argument(it, registries, registryAccess, check) }
                }
                Fields(fields)
            }

            "keybind" -> Fields(mapOf("keybind" to requireString(map["keybind"], "keybind")))
            "score" -> Fields(mapOf("score" to score(map["score"])))
            "selector" -> {
                val fields = linkedMapOf<String, Any?>("selector" to requireString(map["selector"], "selector"))
                (map["separator"] as Any?)?.let { fields["separator"] = of(it, registries, registryAccess, check) }
                Fields(fields)
            }

            "nbt" -> nbt(map, registries, registryAccess, check)
            "object" -> objectContent(map, registries, registryAccess, check)
            null -> when {
                map.containsKey("text") -> Plain(map["text"] as String)
                map.containsKey("translate") -> content(map + ("type" to "translatable"), registries, registryAccess, check)
                map.containsKey("keybind") -> content(map + ("type" to "keybind"), registries, registryAccess, check)
                map.containsKey("score") -> content(map + ("type" to "score"), registries, registryAccess, check)
                map.containsKey("selector") -> content(map + ("type" to "selector"), registries, registryAccess, check)
                map.containsKey("nbt") -> content(map + ("type" to "nbt"), registries, registryAccess, check)
                map.containsKey("atlas") || map.containsKey("player") || map.containsKey("sprite") -> content(map + ("type" to "object"), registries, registryAccess, check)
                else -> Fields(emptyMap())
            }

            else -> throw IllegalArgumentException("Unknown text type $type")
        }
    }

    private data class Fields(override val fields: Map<String, Any?>) : Content

    private fun requireString(value: Any?, what: String): String = value as? String ?: throw IllegalArgumentException("Invalid $what: $value")

    private fun argument(value: Any?, registries: Registries?, registryAccess: Boolean, check: Boolean): Any? = when (value) {
        is Map<*, *>, is List<*> -> of(value, registries, registryAccess, check)
        is String, is Number, is Boolean -> value
        else -> throw IllegalArgumentException("Invalid translatable argument: $value")
    }

    private fun score(value: Any?): Any? {
        val map = value as? Map<*, *> ?: throw IllegalArgumentException("Invalid score: $value")
        return linkedMapOf("name" to requireString(map["name"], "score name"), "objective" to requireString(map["objective"], "score objective"))
    }

    private fun nbt(map: Map<*, *>, registries: Registries?, registryAccess: Boolean, check: Boolean): Content {
        val fields = linkedMapOf<String, Any?>("nbt" to map["nbt"] as String)
        val interpret = map.bool("interpret") ?: false
        val plain = map.bool("plain") ?: false
        require(!(interpret && plain)) { "NBT content both interpreted and plain" }
        if (interpret) fields["interpret"] = true
        if (plain) fields["plain"] = true
        map["separator"]?.let { runCatching { of(it, registries, registryAccess, check) }.getOrNull() }?.let { fields["separator"] = it }
        val source = when (val name = map["source"]) {
            null -> SOURCES.firstOrNull { map.containsKey(it) } ?: throw IllegalArgumentException("NBT content without a source")
            in SOURCES -> name as String
            else -> throw IllegalArgumentException("Unknown NBT source $name")
        }
        fields[source] = requireNotNull(map[source] as? String) { "NBT content without $source" }
        return Fields(fields)
    }

    private val SOURCES = listOf("entity", "block", "storage")

    private fun objectContent(map: Map<*, *>, registries: Registries?, registryAccess: Boolean, check: Boolean): Content {
        val fields = linkedMapOf<String, Any?>()
        val form = when (val name = map["object"]) {
            null -> if (map.containsKey("sprite")) "atlas" else "player"
            "atlas", "player" -> name
            else -> throw IllegalArgumentException("Unknown object type $name")
        }
        if (form == "atlas") {
            fields["sprite"] = DataFormCodec.identifier(requireNotNull(map["sprite"]) { "Atlas object without sprite" })
            map["atlas"]?.let {
                val atlas = DataFormCodec.identifier(it)
                if (atlas != "minecraft:blocks") fields["atlas"] = atlas
            }
        } else {
            fields["player"] = profile(requireNotNull(map["player"]) { "Player object without player" }, check)
            val hat = if (map.containsKey("hat")) requireNotNull(map.bool("hat")) { "Illegal hat" } else true
            if (!hat) fields["hat"] = false
        }
        (map["fallback"] as Any?)?.let { fields["fallback"] = of(it, registries, registryAccess, check) }
        return Fields(fields)
    }

    private fun profile(value: Any?, check: Boolean): Map<String, Any?> {
        val profile = DataFormCodec.profile(value, check)
        val out = linkedMapOf<String, Any?>()
        profile.name?.let { out["name"] = it }
        profile.uuid?.let { out["id"] = DataFormCodec.uuidInts(it) }
        if (profile.properties.isNotEmpty()) out["properties"] = profile.properties.map { property ->
            val entry = linkedMapOf<String, Any?>("name" to property["name"], "value" to property["value"])
            (property["signature"] as String?)?.let { entry["signature"] = it }
            entry
        }
        profile.texture?.let { out["texture"] = it }
        profile.cape?.let { out["cape"] = it }
        profile.elytra?.let { out["elytra"] = it }
        profile.model?.let { out["model"] = if (it) "slim" else "wide" }
        return out
    }

    private fun uuid(value: Any?, string: Boolean = false): IntArray {
        val uuid = when (value) {
            is UUID -> value
            is String -> {
                require(string) { "Illegal uuid $value" }
                UUID.fromString(value)
            }
            else -> return DataFormCodec.uuid(value)
        }
        return DataFormCodec.uuidInts(uuid)
    }

    private fun color(value: String): String {
        if (value in NAMED_COLORS) return value
        require(value.startsWith("#")) { "Illegal color $value" }
        var text = value.substring(1)
        val negative = text.startsWith("-")
        if (text.startsWith("+") || text.startsWith("-")) text = text.substring(1)
        require(text.isNotEmpty() && text.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) { "Illegal color $value" }
        val parsed = text.toIntOrNull(16) ?: throw IllegalArgumentException("Illegal color $value")
        val number = if (negative) -parsed else parsed
        require(number in 0..0xFFFFFF) { "Illegal color $value" }
        return "#%06X".format(number)
    }

    /** A color float list (protocol/item-components): exactly three floats, with alpha 1.0. */
    fun color(floats: List<*>): Int {
        require(floats.size == 3) { "Color needs three floats" }
        return color(floatChannel(floats[0]), floatChannel(floats[1]), floatChannel(floats[2]))
    }

    private fun floatChannel(value: Any?): Float = when (value) {
        is Number -> value.toFloat()
        else -> throw IllegalArgumentException("Color channel must be a number: $value")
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

    private fun style(map: Map<*, *>, registries: Registries?, registryAccess: Boolean, check: Boolean): Map<String, Any?> {
        val out = linkedMapOf<String, Any?>()
        (map["color"] as String?)?.let { out["color"] = color(it) }
        when (val shadow = map["shadow_color"]) {
            null -> {}
            is Int -> out["shadow_color"] = shadow
            is List<*> -> {
                require(shadow.size == 4) { "Shadow color needs four floats" }
                out["shadow_color"] = color(floatChannel(shadow[0]), floatChannel(shadow[1]), floatChannel(shadow[2]), floatChannel(shadow[3]))
            }

            is Number -> out["shadow_color"] = if (shadow is Float || shadow is Double) shadow.toInt() else shadow.toLong().toInt()
            else -> throw IllegalArgumentException("Illegal shadow color")
        }
        for (key in listOf("bold", "italic", "underlined", "strikethrough", "obfuscated")) {
            if (map.containsKey(key)) out[key] = requireNotNull(map.bool(key)) { "Illegal $key" }
        }
        if (map.containsKey("click_event")) {
            val event = map["click_event"] as? Map<*, *> ?: throw IllegalArgumentException("Invalid click event")
            val action = event["action"] as? String ?: throw IllegalArgumentException("Invalid click action")
            val canonical = LinkedHashMap<Any?, Any?>(event)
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
                    val dialog = event["dialog"] ?: throw IllegalArgumentException("show_dialog without dialog")
                    canonical["dialog"] = when (dialog) {
                        is String -> {
                            require(registryAccess) { "Dialog references need registry access: $dialog" }
                            DataFormCodec.identifier(dialog)
                        }

                        is Map<*, *> -> DataFormCodec.dialogDataForm(dialog, registries, registryAccess, check)
                        else -> throw IllegalArgumentException("Invalid dialog $dialog")
                    }
                }

                "change_page" -> require((event["page"] as Number).toInt() >= 1) { "Illegal page" }
                "copy_to_clipboard" -> event["value"] as String
                "custom" -> canonical["id"] = DataFormCodec.identifier(event["id"])
                else -> throw IllegalArgumentException("Unknown click action $action")
            }
            out["click_event"] = canonical
        }
        if (map.containsKey("hover_event")) {
            val event = map["hover_event"] as? Map<*, *> ?: throw IllegalArgumentException("Invalid hover event")
            out["hover_event"] = when (event["action"] as String) {
                "show_text" -> event + ("value" to of(event["value"], registries, registryAccess, check))
                "show_item" -> {
                    val id = DataFormCodec.identifier(event["id"])
                    require(id != "minecraft:air") { "show_item can not show air" }
                    DataFormCodec.reference("item", id)
                    if (registries != null) require(registries.item[ResourceLocation.of(id)] != null) { "Unknown item $id" }
                    val count = event["count"]?.let { (it as Number).toInt() } ?: 1
                    require(count in 1..99) { "Illegal hover count $count" }
                    val item = linkedMapOf<String, Any?>("action" to "show_item", "id" to id)
                    if (count != 1) item["count"] = count
                    event["components"]?.let { raw ->
                        val components = DataFormCodec.patch(raw, registries, registryAccess, check)
                        if (components.isNotEmpty()) item["components"] = components
                    }
                    item
                }

                "show_entity" -> {
                    val entity = linkedMapOf<String, Any?>(
                        "action" to "show_entity",
                        "id" to DataFormCodec.identifier(requireNotNull(event["id"]) { "show_entity without id" }),
                        "uuid" to uuid(requireNotNull(event["uuid"]) { "show_entity without uuid" }, string = true),
                    )
                    (event["name"] as Any?)?.let { entity["name"] = of(it, registries, registryAccess, check) }
                    entity
                }
                else -> throw IllegalArgumentException("Unknown hover action ${event["action"]}")
            }
        }
        (map["insertion"] as String?)?.let { out["insertion"] = it }
        map["font"]?.let { out["font"] = DataFormCodec.identifier(it) }
        return out
    }
}
