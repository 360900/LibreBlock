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

package org.libreblock.data.registries.item.behavior

import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.blocks.flags.FluidKind
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.manager.PropertyStateManager
import org.libreblock.data.registries.blocks.survival.BlockSurvival
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.identified.ResourceLocationUtil
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtil.isLegacySolid
import org.libreblock.tags.MinecraftTagTypes
import kotlin.math.abs

/** Block predicates of `minecraft:rule_based` block state providers: item/use-gaps statements 2 to 8. */
object BlockPredicates {
    const val MAX_OFFSET = 16
    private const val MIN_ANCHOR = -2032
    private const val MAX_ANCHOR = 2031
    private val AIR = minecraft("air")
    private val BIOME = minecraft("worldgen/biome")
    val HEIGHTMAPS = listOf("WORLD_SURFACE_WG", "WORLD_SURFACE", "OCEAN_FLOOR_WG", "OCEAN_FLOOR", "MOTION_BLOCKING", "MOTION_BLOCKING_NO_LEAVES")
    val ANCHORS = setOf("absolute", "above_bottom", "below_top", "relative_to_sea_level")
    val OFFSET_TYPES = setOf("matching_blocks", "matching_block_tag", "solid", "replaceable", "matching_fluids", "has_sturdy_face", "would_survive", "inside_world_bounds")
    val TYPES = OFFSET_TYPES + setOf("all_of", "any_of", "not", "true", "height_range", "below_heightmap", "matching_biomes", "unobstructed", "volume_match")

    /** What predicates read of the client level; a null state is air. */
    interface Level : BlockSurvival.Level {
        val minY: Int
        val height: Int
        val seaLevel: Int

        /** The first free y of [heightmap] in a loaded column, [minY] for an unloaded one, null when the client keeps no such heightmap. */
        fun surface(heightmap: Int, x: Int, z: Int): Int?
        fun biome(position: BlockPosition): Biome?

        /** Whether a non-removed entity that blocks building overlaps [box] with positive volume (combat/interaction 69). */
        fun obstructed(box: AABB): Boolean
    }

    fun Level.inside(y: Int) = y >= minY && y <= minY + height - 1

    fun Level.block(state: BlockState?): Block? = state?.block ?: registries.block[AIR]

    fun Level.isIn(tag: ResourceLocation, state: BlockState?) = tags?.isIn(MinecraftTagTypes.BLOCK, tag, block(state)) == true

    fun type(predicate: Map<*, *>) = predicate["type"]?.toString()?.removePrefix("minecraft:")

    /** The offset as (x, y, z), or null when malformed. */
    fun offset(value: Any?): IntArray? {
        return when (value) {
            null -> intArrayOf(0, 0, 0)
            is IntArray -> value.takeIf { it.size == 3 }
            is List<*> -> {
                if (value.size != 3) return null
                IntArray(3) { value[it].exactInt() ?: return null }
            }

            else -> null
        }
    }

    /** The block state of its full form (`id`, `properties`; data/block-states 6.6), or null when the block is unknown. */
    fun Level.state(map: Map<*, *>): BlockState? {
        var state = registries.block[ResourceLocation.of(map["id"].toString())]?.states?.default ?: return null
        for ((name, value) in map["properties"] as? Map<*, *> ?: emptyMap<Any, Any>()) {
            val property = state.properties.keys.firstOrNull { it.name == name } ?: continue
            val resolved = (state.block.states as? PropertyStateManager)?.value(property, value.toString()) ?: continue
            state = runCatching { state.withProperties(property to resolved) }.getOrNull() ?: continue
        }
        return state
    }

    /** Whether [predicate] holds at [position]; null when it depends on something the client cannot evaluate (a heightmap it does not keep). */
    fun test(predicate: Map<*, *>, level: Level, position: BlockPosition): Boolean? {
        val type = type(predicate)
        val at = if (type in OFFSET_TYPES) offset(predicate["offset"])!!.let { BlockPosition(position.x + it[0], position.y + it[1], position.z + it[2]) } else position
        return when (type) {
            "matching_blocks" -> level.holderSetHas(predicate["blocks"], level[at])
            "matching_block_tag" -> level.isIn(ResourceLocation.of(predicate["tag"].toString()), level[at])
            "all_of" -> {
                for (child in predicate["predicates"] as List<*>) if (!(test(child as Map<*, *>, level, position) ?: return null)) return false
                true
            }

            "any_of" -> {
                for (child in predicate["predicates"] as List<*>) if (test(child as Map<*, *>, level, position) ?: return null) return true
                false
            }

            "not" -> test(predicate["predicate"] as Map<*, *>, level, position)?.not()
            "true" -> true
            "solid" -> level[at].isLegacySolid()
            "replaceable" -> level[at]?.block?.base?.replaceable ?: true
            "matching_fluids" -> level.fluidMatches(predicate, level[at])
            "has_sturdy_face" -> direction(predicate["direction"])?.let { level[at]?.stateFlags?.isFaceSturdy(it) } == true
            "would_survive" -> level.state(predicate["state"] as Map<*, *>)?.let { BlockSurvival.survives(level, at, it) } == true
            "inside_world_bounds" -> level.inside(at.y)
            "height_range" -> position.y >= level.anchor(predicate["min_inclusive"] as Map<*, *>) && position.y <= level.anchor(predicate["max_inclusive"] as Map<*, *>)
            "below_heightmap" -> {
                val type = HEIGHTMAPS.indexOf(predicate["heightmap"].toString())
                val surface = if (!BlockPosition.isValidColumn(position.x, position.z)) level.seaLevel + 1 else level.surface(type, position.x, position.z) ?: return null
                position.y < surface
            }

            "matching_biomes" -> level.biome(position)?.let { level.biomeIn(predicate["biomes"], it) } == true
            "unobstructed" -> !level.obstructed(AABB(position.x.toDouble(), position.y.toDouble(), position.z.toDouble(), position.x + 1.0, position.y + 1.0, position.z + 1.0))
            "volume_match" -> {
                val min = offset(predicate["min"])!!
                val max = offset(predicate["max"])!!
                val match = predicate["match"] as Map<*, *>
                for (x in min[0]..max[0]) for (y in min[1]..max[1]) for (z in min[2]..max[2]) {
                    if (!(test(match, level, BlockPosition(position.x + x, position.y + y, position.z + z)) ?: return null)) return false
                }
                true
            }

            else -> null
        }
    }

    private fun direction(name: Any?): Directions? {
        val text = (name as? String ?: return null).removePrefix("minecraft:")
        return Directions.entries.firstOrNull { it.name.lowercase() == text }
    }

    private fun Level.anchor(anchor: Map<*, *>): Int {
        val (key, value) = anchor.entries.single()
        val v = (value as Number).toInt()
        return when (key.toString()) {
            "absolute" -> v
            "above_bottom" -> minY + v
            "below_top" -> minY + height - 1 - v
            else -> seaLevel + v
        }
    }

    private fun Level.holderSetHas(set: Any?, state: BlockState?): Boolean {
        val block = block(state) ?: return false
        return when (set) {
            is String -> if (set.startsWith("#")) tags?.isIn(MinecraftTagTypes.BLOCK, ResourceLocation.of(set.substring(1)), block) == true else ResourceLocation.of(set) == block.identifier
            is List<*> -> set.any { it != null && ResourceLocation.of(it.toString()) == block.identifier }
            else -> false
        }
    }

    private fun Level.biomeIn(set: Any?, biome: Biome): Boolean = when (set) {
        is String -> if (set.startsWith("#")) tags?.isIn(BIOME, ResourceLocation.of(set.substring(1)), biome) == true else ResourceLocation.of(set) == biome.identifier
        is List<*> -> set.any { it != null && ResourceLocation.of(it.toString()) == biome.identifier }
        else -> false
    }

    /** The contained fluid of [state]: its id and its fluid state properties as value names in value order. */
    fun fluid(state: BlockState?): Pair<ResourceLocation, Map<String, Pair<String, List<String>>>> {
        val content = state?.stateFlags?.fluid ?: return minecraft("empty") to emptyMap()
        val id = when (content.kind) {
            FluidKind.NONE -> return minecraft("empty") to emptyMap()
            FluidKind.WATER -> minecraft("water")
            FluidKind.LAVA -> minecraft("lava")
            FluidKind.OTHER -> content.fluid ?: return minecraft("empty") to emptyMap()
        }
        val source = "source" to (content.source.toString() to listOf("false", "true"))
        val level = "level" to (content.level.toString() to (1..8).map { it.toString() })
        return id to mapOf(source, level)
    }

    private fun Level.fluidMatches(predicate: Map<*, *>, state: BlockState?): Boolean {
        val (id, properties) = fluid(state)
        val matches = when (val set = predicate["fluids"]) {
            is String -> if (set.startsWith("#")) tags?.isIn(MinecraftTagTypes.FLUID, ResourceLocation.of(set.substring(1)), registries.fluid[id]) == true else ResourceLocation.of(set) == id
            is List<*> -> set.any { it != null && ResourceLocation.of(it.toString()) == id }
            else -> false
        }
        if (!matches) return false
        for ((name, expected) in predicate["state"] as? Map<*, *> ?: emptyMap<Any, Any>()) {
            val (value, order) = properties[name.toString()] ?: return false
            val index = order.indexOf(value)
            when (expected) {
                is Map<*, *> -> {
                    expected["min"]?.let { min -> order.indexOf(min.toString()).let { if (it < 0 || index < it) return false } }
                    expected["max"]?.let { max -> order.indexOf(max.toString()).let { if (it < 0 || index > it) return false } }
                }

                else -> if (expected.toString() != value) return false
            }
        }
        return true
    }

    /** The serialized value of the property [name] of this state, or null when it has none. */
    fun BlockState.value(name: String): String? {
        val (property, value) = properties.entries.firstOrNull { it.key.name == name } ?: return null
        return (block.states as? PropertyStateManager)?.name(property, value) ?: value.toString().lowercase()
    }

    /** Decode checks of one predicate; callbacks receive the registry references it names. */
    fun validate(
        predicate: Any?,
        blocks: (String) -> Unit = {},
        fluids: (String) -> Unit = {},
        biomes: (Any) -> Unit = {},
        blockTags: (String) -> Unit = {},
        fluidTags: (String) -> Unit = {},
    ) {
        val map = predicate as? Map<*, *> ?: throw IllegalArgumentException("Expected a block predicate: $predicate")
        val rawType = map["type"]
        require(rawType is String) { "Expected a block predicate type: $predicate" }
        val type = rawType.removePrefix("minecraft:")
        require(type in TYPES) { "Unknown block predicate type $rawType" }
        if (type in OFFSET_TYPES) checkOffset(map["offset"], required = false)
        fun children(key: String) = (map[key] as? List<*> ?: throw IllegalArgumentException("Missing $key")).forEach { validate(it, blocks, fluids, biomes, blockTags, fluidTags) }
        when (type) {
            "matching_blocks" -> elements(map["blocks"] ?: throw IllegalArgumentException("Missing blocks"), blocks, blockTags)
            "matching_block_tag" -> {
                val tag = map["tag"] as? String ?: throw IllegalArgumentException("Missing tag")
                require(!tag.startsWith("#")) { "Block tag id must not start with #: $tag" }
                identifier(tag, "tag")
            }

            "all_of", "any_of" -> children("predicates")
            "not" -> validate(map["predicate"], blocks, fluids, biomes, blockTags, fluidTags)
            "matching_fluids" -> {
                elements(map["fluids"] ?: throw IllegalArgumentException("Missing fluids"), fluids, fluidTags)
                map["state"]?.let { state ->
                    val properties = state as? Map<*, *> ?: throw IllegalArgumentException("Invalid fluid state matcher")
                    for ((key, value) in properties) {
                        require(key is String) { "Invalid fluid state property $key" }
                        when (value) {
                            is String -> Unit
                            is Map<*, *> -> {
                                require(value.keys.all { it == "min" || it == "max" }) { "Invalid fluid state bounds $value" }
                                require(value.values.all { it is String }) { "Invalid fluid state bounds $value" }
                            }

                            else -> throw IllegalArgumentException("Invalid fluid state value $value")
                        }
                    }
                }
            }

            "has_sturdy_face" -> requireNotNull(direction(map["direction"])) { "Unknown direction ${map["direction"]}" }
            "would_survive" -> {
                val state = map["state"] as? Map<*, *> ?: throw IllegalArgumentException("Missing state")
                val rawId = state["id"] as? String ?: throw IllegalArgumentException("Missing state block id")
                blocks(identifier(rawId, "state block id"))
                state["properties"]?.let { properties ->
                    require(properties is Map<*, *> && properties.keys.all { it is String } && properties.values.all { it is String }) { "Invalid block state properties" }
                }
            }
            "height_range" -> for (key in arrayOf("min_inclusive", "max_inclusive")) {
                val anchor = map[key] as? Map<*, *> ?: throw IllegalArgumentException("Missing $key")
                require(anchor.size == 1 && anchor.keys.single().toString() in ANCHORS) { "Invalid vertical anchor $anchor" }
                require(anchor.values.single().exactInt() in MIN_ANCHOR..MAX_ANCHOR) { "Vertical anchor must be an integer in $MIN_ANCHOR..$MAX_ANCHOR: $anchor" }
            }

            "below_heightmap" -> {
                val heightmap = map["heightmap"] as? String ?: throw IllegalArgumentException("Unknown heightmap ${map["heightmap"]}")
                require(heightmap in HEIGHTMAPS) { "Unknown heightmap $heightmap" }
            }
            "matching_biomes" -> {
                val set = map["biomes"] ?: throw IllegalArgumentException("Missing biomes")
                validateHolderSet(set, "biomes")
                biomes(set)
            }
            "unobstructed" -> requireNotNull(offset(map["offset"])) { "Invalid offset" }
            "volume_match" -> {
                val min = checkOffset(map["min"], required = true)
                val max = checkOffset(map["max"], required = true)
                for (axis in 0 until 3) require(min[axis] <= max[axis]) { "Volume min above max" }
                validate(map["match"], blocks, fluids, biomes, blockTags, fluidTags)
            }
        }
    }

    private fun identifier(raw: String, field: String): String {
        val id = try {
            ResourceLocationUtil.identifier(raw)
        } catch (error: IllegalArgumentException) {
            throw IllegalArgumentException("Invalid $field: $raw", error)
        }
        require(id.path.isNotEmpty()) { "Invalid $field: $raw" }
        return id.toString()
    }

    private fun validateHolderSet(value: Any, field: String) {
        when (value) {
            is String -> if (value.startsWith("#")) {
                require(value.length > 1) { "Empty tag in $field" }
                identifier(value.substring(1), field)
            } else identifier(value, field)
            is List<*> -> value.forEach { element ->
                val text = element as? String ?: throw IllegalArgumentException("Invalid $field element $element")
                require(!text.startsWith("#")) { "Tags are not allowed in the $field list" }
                identifier(text, field)
            }
            else -> throw IllegalArgumentException("Invalid $field: $value")
        }
    }

    private fun Any?.exactInt(): Int? {
        val number = this as? Number ?: return null
        return number.toInt().takeIf { it.toDouble() == number.toDouble() }
    }

    private fun checkOffset(value: Any?, required: Boolean): IntArray {
        if (required) requireNotNull(value) { "Missing offset" }
        val offset = offset(value) ?: throw IllegalArgumentException("Invalid offset $value")
        // Int.MIN_VALUE overflows its own negation, so the absolute value stays negative and passes the range check.
        for (component in offset) require(abs(component) <= MAX_OFFSET) { "Offset $component out of range" }
        return offset
    }

    private fun elements(set: Any, element: (String) -> Unit, tag: (String) -> Unit) = when (set) {
        is String -> if (set.startsWith("#")) {
            require(set.length > 1) { "Empty tag" }
            tag(identifier(set.substring(1), "tag"))
        } else element(identifier(set, "holder set"))

        is List<*> -> set.forEach {
            val value = it as? String ?: throw IllegalArgumentException("Invalid holder set element $it")
            require(!value.startsWith("#")) { "Tags are not allowed in holder set lists" }
            element(identifier(value, "holder set element"))
        }

        else -> throw IllegalArgumentException("Invalid holder set $set")
    }
}
