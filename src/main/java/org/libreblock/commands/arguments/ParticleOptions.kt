/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.commands.arguments

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import kotlin.math.floor

private typealias Reader = (Any, CommandRegistryView) -> Any

/** The option compound of each particle type in a command, see spec other/gaps-6 statements 11 and 12 and its Particle option table. */
object ParticleOptions {
    class Invalid(message: String) : Exception(message)

    data class BlockStateValue(val id: ResourceLocation, val properties: Map<String, String>)
    data class ItemValue(val id: ResourceLocation, val count: Int, val components: Map<*, *>)
    data class BlockPositionSource(val x: Int, val y: Int, val z: Int)

    private class Field(val key: String, val read: Reader, val default: Any? = null)

    private val FLOAT: Reader = { value, _ -> number(value).toFloat() }
    private val INT: Reader = { value, _ -> number(value).toInt() }
    private val SCALE: Reader = { value, _ -> number(value).toFloat().also { if (it < 0.01f || it > 4.0f) throw Invalid("Value must be within range [0.01;4.0]: $it") } }
    private val POSITIVE: Reader = { value, _ -> number(value).toInt().also { if (it < 1) throw Invalid("Value must be positive: $it") } }
    private val NON_NEGATIVE: Reader = { value, _ -> number(value).toFloat().also { if (it < 0.0f) throw Invalid("Value must be non-negative: $it") } }
    private val CHANCE: Reader = { value, _ -> number(value).toFloat().also { if (it < 0.0f || it > 1.0f) throw Invalid("Value must be within range [0.0;1.0]: $it") } }
    private val RGB: Reader = { value, _ -> color(value, 3) }
    private val ARGB: Reader = { value, _ -> color(value, 4) }
    private val VECTOR: Reader = { value, _ -> numbers(value, 3).map { it.toDouble() } }
    private val BLOCK_STATE: Reader = ::blockState
    private val ITEM: Reader = ::item
    private val POSITION_SOURCE: Reader = { value, _ -> positionSource(value) }

    private val FORMATS: Map<ResourceLocation, List<Field>> = buildMap {
        for (name in listOf("block", "block_marker", "falling_dust", "dust_pillar", "block_crumble")) put(minecraft(name), listOf(Field("block_state", BLOCK_STATE)))
        put(minecraft("dust"), listOf(Field("color", RGB), Field("scale", SCALE)))
        put(minecraft("dust_color_transition"), listOf(Field("from_color", RGB), Field("to_color", RGB), Field("scale", SCALE)))
        for (name in listOf("effect", "instant_effect")) put(minecraft(name), listOf(Field("color", RGB, -1), Field("power", FLOAT, 1.0f)))
        for (name in listOf("entity_effect", "tinted_leaves", "flash")) put(minecraft(name), listOf(Field("color", ARGB)))
        put(minecraft("dragon_breath"), listOf(Field("power", FLOAT, 1.0f)))
        for (name in listOf("geyser", "geyser_plume")) put(minecraft(name), listOf(Field("water_blocks", POSITIVE)))
        for (name in listOf("geyser_base", "geyser_poof")) put(minecraft(name), listOf(Field("water_blocks", POSITIVE), Field("burst_impulse_base", FLOAT)))
        put(minecraft("sculk_charge"), listOf(Field("roll", FLOAT)))
        put(minecraft("item"), listOf(Field("item", ITEM)))
        put(minecraft("vibration"), listOf(Field("destination", POSITION_SOURCE), Field("arrival_in_ticks", INT)))
        put(minecraft("trail"), listOf(Field("target", VECTOR), Field("color", RGB), Field("duration", POSITIVE)))
        put(minecraft("shriek"), listOf(Field("delay", INT)))
        put(minecraft("current_down"), listOf(Field("radius", NON_NEGATIVE)))
        put(minecraft("bubble_column_up"), listOf(Field("pop_chance", CHANCE, 0.0f)))
    }

    /** The decoded options of [type]; types without a payload accept any compound and ignore it. */
    fun decode(type: ResourceLocation, options: Map<String, Any?>, registries: CommandRegistryView): Map<String, Any> {
        val fields = FORMATS[type] ?: return emptyMap()
        val decoded = LinkedHashMap<String, Any>()
        for (field in fields) {
            val value = options[field.key]
            decoded[field.key] = when {
                value != null -> field.read(value, registries)
                field.default != null -> field.default
                else -> throw Invalid("No key ${field.key} in $options")
            }
        }
        return decoded
    }

    private fun number(value: Any): Number = value as? Number ?: throw Invalid("Not a number: $value")

    private fun numbers(value: Any, size: Int): List<Number> {
        val list = when (value) {
            is List<*> -> value
            is IntArray -> value.toList()
            is ByteArray -> value.toList()
            is LongArray -> value.toList()
            else -> throw Invalid("Not a list: $value")
        }
        if (list.size != size) throw Invalid("Input is not a list of $size elements: $value")
        return list.map { number(it ?: throw Invalid("Not a number: null")) }
    }

    /** Each float channel is floor(v × 255) in single precision, keeping its low 8 bits; an int is used as is. */
    fun channel(value: Float) = floor(value * 255.0f).toInt() and 0xFF

    private fun color(value: Any, channels: Int): Int {
        if (value is Number) return value.toInt()
        val list = numbers(value, channels).map { channel(it.toFloat()) }
        val alpha = if (channels == 4) list[3] else 0xFF
        return (alpha shl 24) or (list[0] shl 16) or (list[1] shl 8) or list[2]
    }

    private fun id(value: Any?): ResourceLocation {
        val text = value as? String ?: throw Invalid("Not a string: $value")
        return runCatching { ResourceLocation.of(text) }.getOrNull() ?: throw Invalid("Not a valid resource location: $text")
    }

    private fun element(registries: CommandRegistryView, registry: ResourceLocation, value: Any?): ResourceLocation {
        val id = id(value)
        if (registries.hasLookupRegistry(registry) && id !in registries.fullElementIds(registry)) throw Invalid("Unknown registry key in $registry: $id")
        return id
    }

    private fun blockState(value: Any, registries: CommandRegistryView): BlockStateValue {
        val map = value as? Map<*, *>
        val id = element(registries, CommandRegistryView.BLOCK_REGISTRY, if (map != null) map["id"] else value)
        val properties = LinkedHashMap(registries.blockDefaultProperties(id) ?: emptyMap())
        val given = map?.get("properties") as? Map<*, *> ?: return BlockStateValue(id, properties)
        val allowed = registries.blockProperties(id) ?: emptyMap()
        for ((key, entry) in given) {
            val values = allowed[key] ?: continue
            if (entry is String && entry in values) properties[key as String] = entry
        }
        return BlockStateValue(id, properties)
    }

    private fun item(value: Any, registries: CommandRegistryView): ItemValue {
        val map = value as? Map<*, *>
        val id = element(registries, CommandRegistryView.ITEM_REGISTRY, if (map != null) map["id"] else value)
        if (id == AIR) throw Invalid("Item must not be minecraft:air")
        val count = map?.get("count")?.let { number(it).toInt() } ?: 1
        if (count < 1 || count > 99) throw Invalid("Value must be within range [1;99]: $count")
        return ItemValue(id, count, patch(map?.get("components") ?: emptyMap<String, Any>(), registries))
    }

    /** The patch map: added "namespace:path" keys with the component's data form, removed "!namespace:path" keys with an empty map; components without a data form are unknown. */
    private fun patch(value: Any, registries: CommandRegistryView): Map<*, *> {
        val map = value as? Map<*, *> ?: throw Invalid("Not a map: $value")
        for ((key, entry) in map) {
            val name = key as? String ?: throw Invalid("Not a string: $key")
            val removed = name.startsWith("!")
            val component = id(name.removePrefix("!"))
            if (!hasDataForm(registries, component)) throw Invalid("Unknown component type: $component")
            if (entry == null) throw Invalid("Missing value for component $component")
            if (removed) {
                if ((entry as? Map<*, *>)?.isEmpty() != true) throw Invalid("Removed component $component must be an empty map: $entry")
                continue
            }
            (ComponentReferences.component(registries, component, entry) ?: ItemComponentSnbtValidator.validate(component, entry))?.let { throw Invalid(it) }
        }
        return map
    }

    private fun hasDataForm(registries: CommandRegistryView, component: ResourceLocation): Boolean {
        if (registries.hasLookupRegistry(CommandRegistryView.DATA_COMPONENT_TYPE_REGISTRY)) return component in registries.nonTransientComponentTypes()
        return component.toString() !in CommandRegistryView.TRANSIENT_COMPONENTS
    }

    private fun positionSource(value: Any): BlockPositionSource {
        val map = value as? Map<*, *> ?: throw Invalid("Not a map: $value")
        return when (id(map["type"] ?: throw Invalid("No key type in $map"))) {
            BLOCK -> numbers(map["pos"] ?: throw Invalid("No key pos in $map"), 3).let { BlockPositionSource(it[0].toInt(), it[1].toInt(), it[2].toInt()) }
            ENTITY -> throw Invalid("Entity position sources are not allowed")
            else -> throw Invalid("Unknown position source type: ${map["type"]}")
        }
    }

    private val AIR = minecraft("air")
    private val BLOCK = minecraft("block")
    private val ENTITY = minecraft("entity")
}
