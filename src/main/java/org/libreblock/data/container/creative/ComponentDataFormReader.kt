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

package org.libreblock.data.container.creative

import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.codec.ComponentDataForm
import org.libreblock.protocol.protocol.buffers.codec.ItemComponentCodecs
import org.libreblock.protocol.protocol.buffers.codec.TextDataForm
import org.libreblock.util.KUtil.toResourceLocation
import org.libreblock.util.json.Jackson

/** Reads a component patch in data form (protocol/item-components) into network values; unsupported types fail. */
object ComponentDataFormReader {
    class UnsupportedComponent(type: ResourceLocation) : IllegalArgumentException("Unsupported component $type")

    private val RARITIES = listOf("common", "uncommon", "rare", "epic")
    private val INTS = setOf("max_stack_size", "max_damage", "damage", "repair_cost", "ominous_bottle_amplifier", "map_id", "enchantable")
    private val UNITS = setOf("unbreakable", "glider", "intangible_projectile", "waxed")

    fun patch(nbt: Map<String, Any>, registries: Registries): ItemComponents {
        val added = LinkedHashMap<ResourceLocation, Any?>()
        val removed = LinkedHashSet<ResourceLocation>()
        for ((key, value) in nbt) {
            if (key.startsWith("!")) {
                removed += key.substring(1).toResourceLocation()
                continue
            }
            val type = key.toResourceLocation()
            added[type] = read(type, value, registries)
        }
        return ItemComponents(added, removed)
    }

    private fun synced(registries: Registries, registry: String, name: Any?): Int {
        val id = registries.synced[minecraft(registry)]?.indexOfFirst { it.first == name.toString().toResourceLocation() } ?: -1
        require(id >= 0) { "Unknown $registry: $name" }
        return id
    }

    private fun effect(registries: Registries, name: Any?): Int {
        val effect = registries.statusEffect[name.toString().toResourceLocation()] ?: throw IllegalArgumentException("Unknown effect: $name")
        return registries.statusEffect.getId(effect)
    }

    private fun bool(value: Any?): Boolean = when (value) { is Boolean -> value; is Number -> value.toDouble() != 0.0; else -> false }
    private fun filterableString(value: Any?) = if (value is Map<*, *> && ("raw" in value || "filtered" in value)) Pair(value["raw"] as String, value["filtered"] as String?) else Pair(value as String, null)
    private fun pageText(value: Any?) = TextDataForm.of(value).also { require(Jackson.MAPPER.writeValueAsString(it).length <= 32767) { "Book page JSON too long" } }

    @Suppress("UNCHECKED_CAST")
    private fun read(type: ResourceLocation, value: Any, registries: Registries): Any? {
        if (type.namespace != "minecraft") throw UnsupportedComponent(type)
        val path = type.path
        return when {
            path in INTS -> (value as Number).toInt().also { number -> when (path) {
                "max_stack_size" -> require(number in 1..99) { "Max stack size $number" }
                "max_damage" -> require(number >= 1) { "Max damage $number" }
                "damage", "repair_cost" -> require(number >= 0) { "Negative value $number" }
                "ominous_bottle_amplifier" -> require(number in 0..4) { "Amplifier $number" }
                "enchantable" -> require(number >= 1) { "Enchantable $number" }
            } }
            path in UNITS -> Unit
            path == "dyed_color" -> if (value is List<*>) TextDataForm.color(value.also { require(it.size == 3) { "Dyed color needs three floats" } }) else (value as Number).toInt()
            path == "custom_data" -> value
            path == "rarity" -> RARITIES.indexOf(value).also { require(it >= 0) }
            path == "custom_name" || path == "item_name" -> TextDataForm.of(value)
            path == "lore" -> (value as List<Any?>).map { TextDataForm.of(it) }
            path == "enchantments" || path == "stored_enchantments" -> (value as Map<String, Any>).entries.associateTo(LinkedHashMap()) { (name, level) -> synced(registries, "enchantment", name) to (level as Number).toInt().also { require(it in 1..255) { "Enchantment level $it" } } }
            path == "potion_contents" -> {
                val map = value as Map<String, Any?>
                require((map["custom_effects"] as List<*>?).isNullOrEmpty()) { "Custom effects" }
                linkedMapOf("potion_id" to map["potion"]?.let { registries.potion.getId(it.toString().toResourceLocation()).also { id -> require(id >= 0) } }, "custom_color" to (map["custom_color"] as Number?)?.toInt(), "custom_effects" to emptyList<Any>(), "custom_name" to map["custom_name"])
            }
            path == "suspicious_stew_effects" -> (value as List<Map<String, Any?>>).map { linkedMapOf("type_id" to effect(registries, it["id"]), "duration" to ((it["duration"] as Number?)?.toInt() ?: 160)) }
            path == "block_state" -> (value as Map<String, Any?>).map { (name, state) -> mapOf("name" to name, "value" to state.toString()) }
            path == "writable_book_content" -> {
                val pages = (value as? Map<*, *>)?.get("pages") as? List<*> ?: emptyList<Any>()
                require(pages.size <= 100) { "Too many pages: ${pages.size}" }
                linkedMapOf("pages" to pages.map { page -> val (raw, filtered) = filterableString(page); require(raw.length <= ItemComponentCodecs.BOOK_PAGE_LIMIT) { "Book page too long" }; filtered?.let { require(it.length <= ItemComponentCodecs.BOOK_PAGE_LIMIT) { "Book page too long" } }; linkedMapOf("raw" to raw, "filtered" to filtered) })
            }
            path == "written_book_content" -> {
                val map = value as Map<String, Any?>
                val (rawTitle, filteredTitle) = filterableString(map["title"])
                require(rawTitle.length <= ItemComponentCodecs.BOOK_TITLE_LIMIT) { "Title too long" }; filteredTitle?.let { require(it.length <= ItemComponentCodecs.BOOK_TITLE_LIMIT) { "Title too long" } }
                val author = map["author"] as String; require(author.length <= 32767) { "Author too long" }
                val generation = (map["generation"] as? Number)?.toInt() ?: 0; require(generation in 0..3) { "Generation $generation outside 0..3" }
                val pages = (map["pages"] as? List<*>) ?: emptyList<Any>()
                linkedMapOf(
                    "title" to linkedMapOf("raw" to rawTitle, "filtered" to filteredTitle), "author" to author, "generation" to generation,
                    "pages" to pages.map { page -> val pageMap = if (page is Map<*, *> && ("raw" in page || "filtered" in page) && "text" !in page && "translate" !in page) page else null; linkedMapOf("raw" to pageText(pageMap?.get("raw") ?: page), "filtered" to pageMap?.get("filtered")?.let(::pageText)) },
                    "resolved" to bool(map["resolved"]),
                )
            }
            path == "fireworks" -> {
                val map = value as Map<String, Any?>
                require((map["explosions"] as List<*>?).isNullOrEmpty()) { "Explosions" }
                linkedMapOf("flight_duration" to ((map["flight_duration"] as Number?)?.toInt() ?: 0), "explosions" to emptyList<Any>())
            }
            path == "instrument" -> Codecs.IdOr<Any?>(synced(registries, "instrument", value), null)
            path == "painting/variant" -> Codecs.IdOr<Any?>(synced(registries, "painting_variant", value), null)
            path == "banner_patterns" -> (value as List<Map<String, Any?>>).map { layer ->
                mapOf("pattern" to Codecs.IdOr<Any?>(synced(registries, "banner_pattern", layer["pattern"]), null), "color" to ComponentDataForm.DYE_COLORS.indexOf(layer["color"]).also { require(it >= 0) })
            }
            path == "tooltip_display" -> {
                val map = value as Map<String, Any?>
                linkedMapOf(
                    "split_lines" to ((map["split_lines"] as Number?)?.toInt() ?: 1).let { it != 0 },
                    "hide_tooltip" to ((map["hide_tooltip"] as Number?)?.toInt() ?: 0).let { it != 0 },
                    "hidden_components" to ((map["hidden_components"] as List<*>?) ?: emptyList<Any>()).map { registries.dataComponentType.getId(it.toString().toResourceLocation()).also { id -> require(id >= 0) } }.distinct(),
                )
            }
            else -> throw UnsupportedComponent(type)
        }
    }
}
