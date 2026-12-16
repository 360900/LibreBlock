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
import org.libreblock.protocol.protocol.buffers.codec.TextDataForm
import org.libreblock.util.KUtil.toResourceLocation

/** Reads a component patch in data form (protocol/item-components) into network values; unsupported types fail. */
object ComponentDataFormReader {
    private val RARITIES = listOf("common", "uncommon", "rare", "epic")
    private val INTS = setOf("max_stack_size", "max_damage", "damage", "repair_cost", "ominous_bottle_amplifier", "map_id", "enchantable", "dyed_color")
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

    @Suppress("UNCHECKED_CAST")
    private fun read(type: ResourceLocation, value: Any, registries: Registries): Any? {
        if (type.namespace != "minecraft") throw IllegalArgumentException("Unsupported component $type")
        val path = type.path
        return when {
            path in INTS -> (value as Number).toInt()
            path in UNITS -> Unit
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
            else -> throw IllegalArgumentException("Unsupported component $type")
        }
    }
}
