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

import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.synced.SyncedSchemas
import org.libreblock.protocol.protocol.buffers.codec.DataFormCodec.bool
import org.libreblock.protocol.protocol.buffers.codec.DataFormCodec.double
import org.libreblock.protocol.protocol.buffers.codec.DataFormCodec.float
import org.libreblock.protocol.protocol.buffers.codec.DataFormCodec.identifier
import org.libreblock.protocol.protocol.buffers.codec.DataFormCodec.int
import org.libreblock.protocol.protocol.buffers.codec.DataFormCodec.list
import org.libreblock.protocol.protocol.buffers.codec.DataFormCodec.map
import org.libreblock.protocol.protocol.buffers.codec.DataFormCodec.string

private typealias Check = (Any?) -> Unit

/** Decides whether an inline world generation feature is valid; nothing is generated. References are looked up in the parse getters of [registries]. */
class InlineFeatures(private val registries: CommandRegistryView) {

    private fun fail(message: String): Nothing = throw IllegalArgumentException(message)
    private fun missing(key: String): Nothing = fail("Missing $key")

    /** Checks the [fields] of a map; a key with a trailing `?` may be absent. Other keys are ignored. */
    private fun fields(value: Any?, vararg fields: Pair<String, Check>) {
        val map = map(value)
        for ((key, check) in fields) {
            val raw = map[key.removeSuffix("?")]
            if (raw != null) check(raw) else if (!key.endsWith("?")) missing(key)
        }
    }

    private fun record(vararg fields: Pair<String, Check>): Check = { fields(it, *fields) }
    private fun type(value: Any?, key: String = "type") = identifier(map(value)[key] ?: missing(key)).removePrefix("minecraft:")

    private val any: Check = {}
    private val flag: Check = { bool(it) }
    private val integer: Check = { int(it) }
    private val decimal: Check = { float(it) }
    private val id: Check = { identifier(it) }
    private fun ints(min: Int, max: Int = Int.MAX_VALUE): Check = { value -> int(value).let { require(it in min..max) { "Value $it outside $min..$max" } } }
    private fun floats(min: Float, max: Float): Check = { value -> float(value).let { require(it in min..max) { "Value $it outside $min..$max" } } }
    private val chance = floats(0.0f, 1.0f)
    private fun name(vararg names: String): Check = { value -> require(string(value) in names) { "Unknown name $value" } }
    private fun each(check: Check): Check = { list(it).forEach(check) }
    private fun nonEmpty(check: Check): Check = { value -> list(value).also { require(it.isNotEmpty()) { "Empty list" } }.forEach(check) }

    private fun weighted(check: Check, min: Long = 0L): Check = { value ->
        var total = 0L
        for (entry in list(value)) {
            fields(entry, "data" to check, "weight" to ints(0))
            total += int(map(entry)["weight"])
        }
        require(total in min..Int.MAX_VALUE) { "Total weight $total outside $min..${Int.MAX_VALUE}" }
    }

    private fun reference(registry: String): Check = { value ->
        val id = identifier(value)
        require(registries.hasElementInParseGetters(minecraft(registry), ResourceLocation.of(id))) { "Unknown registry key in minecraft:$registry: $id" }
    }

    /** A tag, a list or one bare element. */
    private fun holders(registry: String): Check {
        val element = reference(registry)
        return { value ->
            if (value is String && value.startsWith("#")) {
                val id = identifier(value.substring(1))
                require(registries.hasTagInParseGetters(minecraft(registry), ResourceLocation.of(id))) { "Unknown tag in minecraft:$registry: $id" }
            } else if (value is String) element(value) else list(value).forEach(element)
        }
    }

    private val block = reference("block")
    private val blocks = holders("block")
    private val direction = name(*Directions.VALUES.map { it.name.lowercase() }.toTypedArray())
    private val vertical = name("up", "down")
    private val heightmap = name("WORLD_SURFACE_WG", "WORLD_SURFACE", "OCEAN_FLOOR_WG", "OCEAN_FLOOR", "MOTION_BLOCKING", "MOTION_BLOCKING_NO_LEAVES")

    private fun coordinates(value: Any?): List<Int> = list(value).map(::int).also { require(it.size == 3) { "Expected three coordinates: $value" } }
    private val position: Check = { coordinates(it) }
    private fun near(value: Any?): List<Int> = coordinates(value).also { all -> require(all.all { it in -16..16 }) { "Offset $all outside -16..16" } }
    private val offset: Check = { near(it) }

    private val blockState: Check = { value -> block(if (value is String) value else map(value)["id"] ?: missing("id")) }
    private val blockStateMap: Check = { blockState(map(it)) }

    private fun valid(check: Check, value: Any?): Exception? = try {
        check(value)
        null
    } catch (error: Exception) {
        error
    }

    /** An id, or a map that is either a block state or a typed provider, not both. */
    private val provider: Check = { value ->
        if (value is String) {
            val id = ResourceLocation.of(identifier(value))
            require(id in registries.fullElementIds(PROVIDERS)) { "Unknown registry key in $PROVIDERS: $id" }
        } else {
            val state = valid(blockStateMap, value)
            val typed = valid(::typedProvider, value)
            if (state == null && typed == null) fail("Both a block state and a block state provider: $value")
            if (state != null && typed != null) throw if ("type" in map(value)) typed else state
        }
    }

    private fun typedProvider(value: Any?) {
        val noise = arrayOf<Pair<String, Check>>("seed" to integer, "noise" to { SyncedSchemas.noise(it) }, "scale" to positive)
        when (val type = type(value)) {
            "simple" -> fields(value, "state" to blockState)
            "rule_based" -> fields(value, "fallback?" to provider, "rules" to each(record("if_true" to ::predicate, "then" to provider)))
            "copy_properties" -> fields(value, "source" to provider)
            "weighted" -> fields(value, "entries" to nonEmpty(any), "entries" to weighted(blockState))
            "random_block" -> fields(value, "blocks" to blocks)
            "rotated" -> fields(value, "state" to provider, "direction?" to direction)
            "randomized_int" -> fields(value, "source" to provider, "property" to { string(it) }, "values" to provided())
            "noise" -> fields(value, *noise, "states" to nonEmpty(blockState))
            "noise_threshold" -> fields(value, *noise, "threshold" to floats(-1.0f, 1.0f), "high_chance" to chance, "default_state" to blockState, "low_states" to nonEmpty(blockState), "high_states" to nonEmpty(blockState))
            "dual_noise" -> fields(value, *noise, "states" to nonEmpty(blockState), "variety" to { SyncedSchemas.variety(it) }, "slow_noise" to { SyncedSchemas.noise(it) }, "slow_scale" to positive)
            else -> fail("Unknown block state provider type $type")
        }
    }

    private val positive: Check = { value -> float(value).let { require(it > 0.0f && it.isFinite()) { "Scale $it is not positive" } } }

    private fun span(value: Any?, min: String, max: String) = map(value).let { Pair(int(it[min] ?: missing(min)), int(it[max] ?: missing(max))) }.also { require(it.first <= it.second) { "Minimum ${it.first} above maximum ${it.second}" } }

    /** The lowest and highest value of an int provider. */
    private fun intRange(value: Any?): Pair<Int, Int> {
        if (value is Number) return int(value).let { Pair(it, it) }
        return when (val type = type(value)) {
            "constant" -> int(map(value)["value"] ?: missing("value")).let { Pair(it, it) }
            "uniform", "biased_to_bottom", "very_biased_to_bottom" -> span(value, "min_inclusive", "max_inclusive")
            "clamped" -> {
                val (min, max) = span(value, "min_inclusive", "max_inclusive")
                val source = intRange(map(value)["source"] ?: missing("source"))
                Pair(maxOf(source.first, min), minOf(source.second, max))
            }

            "weighted_list" -> {
                val ranges = ArrayList<Pair<Int, Int>>()
                fields(value, "distribution" to weighted({ ranges += intRange(it) }, min = 1L))
                Pair(ranges.minOf { it.first }, ranges.maxOf { it.second })
            }

            "clamped_normal" -> fields(value, "mean" to decimal, "deviation" to decimal).let { span(value, "min_inclusive", "max_inclusive") }
            "trapezoid" -> span(value, "min", "max").also { (min, max) ->
                val plateau = int(map(value)["plateau"] ?: missing("plateau"))
                require(plateau <= max.toLong() - min) { "Plateau $plateau wider than its range" }
            }

            else -> fail("Unknown int provider type $type")
        }
    }

    private fun floatRange(value: Any?): Pair<Float, Float> {
        if (value is Number) return float(value).let { Pair(it, it) }
        fun value(key: String) = float(map(value)[key] ?: missing(key))
        fun ordered(min: Float, max: Float) = Pair(min, max).also { require(min <= max) { "Minimum $min above maximum $max" } }
        return when (val type = type(value)) {
            "constant" -> value("value").let { Pair(it, it) }
            "uniform" -> Pair(value("min_inclusive"), value("max_exclusive")).also { require(it.first < it.second) { "Minimum ${it.first} not below maximum ${it.second}" } }
            "clamped_normal" -> fields(value, "mean" to decimal, "deviation" to decimal).let { ordered(value("min"), value("max")) }
            "trapezoid" -> ordered(value("min"), value("max")).also { (min, max) -> require(value("plateau") <= max - min) { "Plateau wider than its range" } }
            else -> fail("Unknown float provider type $type")
        }
    }

    private fun provided(min: Int = Int.MIN_VALUE, max: Int = Int.MAX_VALUE): Check = { value -> intRange(value).let { require(it.first >= min && it.second <= max) { "Provider range ${it.first}..${it.second} outside $min..$max" } } }
    private fun providedFloat(min: Float, max: Float): Check = { value -> floatRange(value).let { require(it.first >= min && it.second <= max) { "Provider range ${it.first}..${it.second} outside $min..$max" } } }

    private val anchor: Check = { value ->
        val (key, distance) = map(value).entries.singleOrNull() ?: fail("Expected one anchor: $value")
        require(key in ANCHORS) { "Unknown anchor $key" }
        ints(-2032, 2031)(distance)
    }

    private fun height(value: Any?) {
        if ("type" !in map(value)) return anchor(value)
        val span = arrayOf<Pair<String, Check>>("min_inclusive" to anchor, "max_inclusive" to anchor)
        when (val type = type(value)) {
            "constant" -> fields(value, "value" to anchor)
            "uniform" -> fields(value, *span)
            "biased_to_bottom", "very_biased_to_bottom" -> fields(value, *span, "inner?" to ints(1))
            "trapezoid" -> fields(value, *span, "plateau?" to integer)
            "weighted_list" -> fields(value, "distribution" to weighted(::height, min = 1L))
            else -> fail("Unknown height provider type $type")
        }
    }

    private val fluidProperty: Check = { if (it is String) Unit else fields(it, "min?" to { min -> string(min) }, "max?" to { max -> string(max) }) }

    private fun predicate(value: Any?) {
        val at = "offset?" to offset
        when (val type = type(value)) {
            "true" -> Unit
            "solid", "replaceable", "inside_world_bounds" -> fields(value, at)
            "unobstructed" -> fields(value, "offset?" to position)
            "matching_blocks" -> fields(value, at, "blocks" to blocks)
            "matching_block_tag" -> fields(value, at, "tag" to id)
            "matching_fluids" -> fields(value, at, "fluids" to holders("fluid"), "state?" to { map(it).values.forEach(fluidProperty) })
            "matching_biomes" -> fields(value, "biomes" to holders("worldgen/biome"))
            "has_sturdy_face" -> fields(value, at, "direction" to direction)
            "would_survive" -> fields(value, at, "state" to blockState)
            "any_of", "all_of" -> fields(value, "predicates" to each(::predicate))
            "not" -> fields(value, "predicate" to ::predicate)
            "height_range" -> fields(value, "min_inclusive" to anchor, "max_inclusive" to anchor)
            "volume_match" -> {
                fields(value, "min" to offset, "max" to offset, "match" to ::predicate)
                require(near(map(value)["min"]).zip(near(map(value)["max"])).all { (min, max) -> min <= max }) { "Volume minimum above its maximum" }
            }

            "below_heightmap" -> fields(value, "heightmap" to heightmap)
            else -> fail("Unknown block predicate type $type")
        }
    }

    private val modifiers = each(::modifier)

    private fun modifier(value: Any?) {
        when (val type = type(value)) {
            "biome", "in_square" -> Unit
            "block_predicate_filter" -> fields(value, "predicate" to ::predicate)
            "rarity_filter" -> fields(value, "chance" to ints(1))
            "random_chance" -> fields(value, "chance" to chance)
            "surface_relative_threshold_filter" -> fields(value, "heightmap" to heightmap, "min_inclusive?" to integer, "max_inclusive?" to integer)
            "surface_water_depth_filter" -> fields(value, "max_water_depth" to integer)
            "count" -> fields(value, "count" to provided(0, 4096))
            "count_on_every_layer" -> fields(value, "count" to provided(0, 256))
            "noise_based_count" -> fields(value, "noise_to_count_ratio" to integer, "noise_factor" to { double(it) }, "noise_offset?" to { double(it) })
            "noise_threshold_count" -> fields(value, "noise_level" to { double(it) }, "below_noise" to integer, "above_noise" to integer)
            "cuboid" -> fields(value, "xz_size" to provided(1, 16), "y_size" to provided(1, 16), "include_edges?" to flag, "include_interior?" to flag)
            "environment_scan" -> fields(value, "direction_of_search" to vertical, "target_condition" to ::predicate, "allowed_search_condition?" to ::predicate, "max_steps" to ints(1, 32))
            "heightmap" -> fields(value, "heightmap" to heightmap)
            "height_range" -> fields(value, "height" to ::height)
            "offset" -> fields(value, "x" to provided(-16, 16), "y" to provided(-16, 16), "z" to provided(-16, 16))
            "randomly_selected" -> fields(value, "placements" to nonEmpty(::modifier))
            "fixed_placement" -> fields(value, "positions" to nonEmpty(position))
            else -> fail("Unknown placement modifier type $type")
        }
    }

    /** Any id is accepted: the client has neither features nor placed features. */
    private val placed: Check = { value -> if (value is String) id(value) else fields(value, "feature" to { if (it is String) id(it) else check(it) }, "placement" to modifiers) }
    private val placedSet: Check = { value ->
        when {
            value is String && value.startsWith("#") -> id(value.substring(1))
            value is String || value is Map<*, *> -> placed(value)
            else -> nonEmpty(placed)(value)
        }
    }

    private fun trunk(value: Any?) {
        fields(value, "base_height" to ints(0, 32), "height_rand_a" to ints(0, 24), "height_rand_b" to ints(0, 24))
        when (val type = type(value)) {
            "forking_trunk_placer", "giant_trunk_placer", "mega_jungle_trunk_placer", "dark_oak_trunk_placer", "fancy_trunk_placer" -> Unit
            "straight_trunk_placer" -> fields(value, "trunk_width?" to provided(1))
            "bending_trunk_placer" -> fields(value, "min_height_for_leaves?" to ints(1), "bend_length" to provided(1, 64))
            "upwards_branching_trunk_placer" -> fields(value, "extra_branch_steps" to provided(1), "place_branch_per_log_probability" to chance, "extra_branch_length" to provided(0), "can_grow_through" to blocks)
            "cherry_trunk_placer" -> fields(value, "branch_count" to provided(1, 3), "branch_horizontal_length" to provided(2, 16), "branch_start_offset_from_top" to { raw ->
                val (min, max) = span(raw, "min_inclusive", "max_inclusive")
                require(min >= -16 && max <= 0 && max > min) { "Invalid branch start offset $min..$max" }
            }, "branch_end_offset_from_top" to provided(-16, 16))

            "poplar_trunk_placer" -> fields(value, "trunk_height_above_branches" to provided(0, 8), "branch_amount" to provided(1, 4))
            else -> fail("Unknown trunk placer type $type")
        }
    }

    private fun foliage(value: Any?) {
        fields(value, "radius" to provided(0, 16), "offset" to provided(0, 16))
        when (val type = type(value)) {
            "acacia_foliage_placer", "dark_oak_foliage_placer" -> Unit
            "blob_foliage_placer", "bush_foliage_placer", "fancy_foliage_placer", "jungle_foliage_placer" -> fields(value, "height" to ints(0, 16))
            "spruce_foliage_placer" -> fields(value, "trunk_height" to provided(0, 24))
            "pine_foliage_placer" -> fields(value, "height" to provided(0, 24))
            "mega_pine_foliage_placer" -> fields(value, "crown_height" to provided(0, 24))
            "random_spread_foliage_placer" -> fields(value, "foliage_height" to provided(1, 512), "leaf_placement_attempts" to ints(0, 256))
            "cherry_foliage_placer" -> fields(value, "height" to provided(4, 16), "wide_bottom_layer_hole_chance" to chance, "corner_hole_chance" to chance, "hanging_leaves_chance" to chance, "hanging_leaves_extension_chance" to chance)
            "poplar_foliage_placer" -> fields(value, "height" to provided(5, 16), "side_hole_chance" to chance)
            else -> fail("Unknown foliage placer type $type")
        }
    }

    private fun roots(value: Any?) = when (val type = type(value)) {
        "mangrove_root_placer" -> fields(
            value, "trunk_offset_y" to provided(), "root_provider" to provider, "above_root_placement?" to record("above_root_provider" to provider, "above_root_placement_chance" to chance),
            "mangrove_root_placement" to record("can_grow_through" to blocks, "muddy_roots_in" to blocks, "muddy_roots_provider" to provider, "max_root_width" to ints(1, 12), "max_root_length" to ints(1, 64), "random_skew_chance" to chance),
        )

        else -> fail("Unknown root placer type $type")
    }

    private fun minimumSize(value: Any?) {
        val clipped = "min_clipped_height?" to ints(0, 80)
        when (val type = type(value)) {
            "two_layers_feature_size" -> fields(value, "limit?" to ints(0, 81), "lower_size?" to ints(0, 16), "upper_size?" to ints(0, 16), clipped)
            "three_layers_feature_size" -> fields(value, "limit?" to ints(0, 80), "upper_limit?" to ints(0, 80), "lower_size?" to ints(0, 16), "middle_size?" to ints(0, 16), "upper_size?" to ints(0, 16), clipped)
            else -> fail("Unknown feature size type $type")
        }
    }

    private val decorators = each(::decorator)

    private fun decorator(value: Any?) = when (val type = type(value)) {
        "trunk_vine" -> Unit
        "leave_vine", "creaking_heart", "cocoa", "beehive", "shelf_mushroom" -> fields(value, "probability" to chance)
        "pale_moss" -> fields(value, "leaves_probability" to chance, "trunk_probability" to chance, "ground_probability" to chance)
        "alter_ground" -> fields(value, "provider" to provider)
        "attached_to_leaves" -> fields(value, "probability" to chance, "exclusion_radius_xz" to ints(0, 16), "exclusion_radius_y" to ints(0, 16), "block_provider" to provider, "required_empty_blocks" to ints(1, 16), "directions" to nonEmpty(direction))
        "attached_to_logs" -> fields(value, "probability" to chance, "block_provider" to provider, "directions" to nonEmpty(direction))
        "place_on_ground" -> fields(value, "tries?" to ints(1), "radius?" to ints(0), "height?" to ints(0), "block_state_provider" to provider)
        else -> fail("Unknown tree decorator type $type")
    }

    private fun rule(value: Any?) {
        when (val type = type(value, "predicate_type")) {
            "always_true" -> Unit
            "block_match" -> fields(value, "block" to block)
            "blockstate_match" -> fields(value, "block_state" to blockState)
            "tag_match" -> fields(value, "tag" to id)
            "random_block_match" -> fields(value, "block" to block, "probability" to decimal)
            "random_blockstate_match" -> fields(value, "block_state" to blockState, "probability" to decimal)
            "height_match" -> fields(value, "min_inclusive" to integer, "max_inclusive" to integer)
            "all_of", "any_of" -> fields(value, "rules" to each(::rule))
            "not" -> fields(value, "rule" to ::rule)
            else -> fail("Unknown rule test type $type")
        }
    }

    private val processors: Check = { value ->
        when (value) {
            is String -> id(value)
            is Map<*, *> -> fields(value, "processors" to each(::processor))
            else -> each(::processor)(value)
        }
    }

    private fun processor(value: Any?) {
        when (val type = type(value, "processor_type")) {
            "blackstone_replace", "jigsaw_replacement", "lava_submerged_block", "nop" -> Unit
            "block_age" -> fields(value, "mossiness" to decimal)
            "block_ignore" -> fields(value, "blocks" to each(blockState))
            "block_rot" -> fields(value, "rottable_blocks?" to blocks, "integrity" to chance)
            "capped" -> fields(value, "delegate" to ::processor, "limit" to provided(1))
            "gravity" -> fields(value, "heightmap?" to heightmap, "offset?" to integer)
            "protected_blocks" -> fields(value, "value" to blocks)
            // an unreadable position predicate or block entity modifier takes its default
            "rule" -> fields(value, "rules" to each(record("input_predicate" to ::rule, "location_predicate" to ::rule, "output_state" to blockState)))
            else -> fail("Unknown processor type $type")
        }
    }

    private val ores = each(record("target" to ::rule, "state" to blockState))

    private val geode = arrayOf(
        "blocks" to record(
            "filling_provider" to provider, "inner_layer_provider" to provider, "alternate_inner_layer_provider" to provider, "middle_layer_provider" to provider, "outer_layer_provider" to provider,
            "inner_placements" to nonEmpty(blockState), "cannot_replace" to blocks, "invalid_blocks" to blocks,
        ),
        "layers" to floats(0.01f, 50.0f).let { record("filling?" to it, "inner_layer?" to it, "middle_layer?" to it, "outer_layer?" to it) },
        "crack" to record("generate_crack_chance?" to chance, "base_crack_size?" to floats(0.0f, 5.0f), "crack_point_offset?" to ints(0, 10)),
        "use_potential_placements_chance?" to chance, "use_alternate_layer0_chance?" to chance, "placements_require_layer0_alternate?" to flag,
        "outer_wall_distance?" to provided(1, 20), "distribution_points?" to provided(1, 20), "point_offset?" to provided(0, 10),
        "min_gen_offset?" to integer, "max_gen_offset?" to integer, "noise_multiplier?" to chance, "invalid_blocks_threshold" to integer,
    )

    private fun fossil(value: Any?) {
        fields(value, "fossil_structures" to nonEmpty(id), "overlay_structures" to nonEmpty(id), "fossil_processors" to processors, "overlay_processors" to processors, "max_empty_corners_allowed" to ints(0, 7))
        require(list(map(value)["fossil_structures"]).size == list(map(value)["overlay_structures"]).size) { "Fossil and overlay structures differ in number" }
    }

    /** Fails when [value] is not a valid inline feature. */
    fun check(value: Any?) {
        when (val type = type(value)) {
            "blue_ice", "bonus_chest", "chorus_plant", "end_island", "end_platform", "freeze_top_layer", "monster_room", "no_op", "vines", "void_start_platform" -> Unit
            "bamboo" -> fields(value, "probability" to chance)
            "block_blob" -> fields(value, "state" to blockState, "can_place_on" to ::predicate)
            "block_column" -> fields(value, "layers" to each(record("height" to provided(0), "provider" to provider)), "direction" to direction, "allowed_placement" to ::predicate, "prioritize_tip" to flag)
            "block_pile" -> fields(value, "state_provider" to provider)
            "coral_claw", "coral_tree" -> fields(value, "feature" to placed)
            "crevasse" -> fields(
                value, "max_width" to ints(2, 8), "max_length" to ints(4, 16), "min_footprint" to ints(1, 32), "cursor_surface_search_range" to ints(1), "column_surface_search_range" to ints(1), "twistiness" to floats(0.0f, 16.0f), "tapering" to chance, "turn_factor" to chance,
                "carve_depth" to provided(1), "fill_depth" to provided(1), "surface_block" to provider, "fill_block" to provider, "carvable_blocks" to ::predicate, "acceptable_barrier" to ::predicate,
            )

            "delta_feature" -> fields(value, "contents" to blockState, "rim" to blockState, "size" to provided(0, 16), "rim_size" to provided(0, 16))
            "disk" -> fields(value, "state_provider" to provider, "target" to ::predicate, "radius" to provided(0, 8), "half_height" to ints(0, 4))
            "end_gateway" -> fields(value, "exit?" to position, "exact" to flag)
            "end_podium" -> fields(value, "active?" to flag)
            "end_spike" -> fields(value, "spikes" to each(record("centerX?" to integer, "centerZ?" to integer, "radius?" to integer, "height?" to integer, "guarded?" to flag)), "crystal_invulnerable?" to flag, "crystal_beam_target?" to position)
            "fallen_tree" -> fields(value, "trunk_provider" to provider, "log_length" to provided(0, 16), "stump_decorators" to decorators, "log_decorators" to decorators)
            "fill_layer" -> fields(value, "height" to ints(0, 4064), "state" to blockState)
            "fossil" -> fossil(value)
            "geode" -> fields(value, *geode)
            "huge_brown_mushroom", "huge_red_mushroom" -> fields(value, "cap_provider" to provider, "stem_provider" to provider, "foliage_radius?" to integer, "can_place_on" to ::predicate)
            "huge_fungus" -> fields(value, "valid_base_block" to blockState, "stem_state" to blockState, "hat_state" to blockState, "decor_state" to blockState, "replaceable_blocks" to ::predicate, "planted?" to flag)
            "iceberg" -> fields(value, "state" to blockState)
            "lake" -> fields(value, "fluid" to provider, "barrier" to provider, "can_place_feature" to ::predicate, "can_replace_with_air_or_fluid" to ::predicate, "can_replace_with_barrier" to ::predicate)
            "large_speleothem" -> fields(
                value, "base_block" to blockState, "replaceable_blocks" to blocks, "floor_to_ceiling_search_range?" to ints(1, 512), "column_radius" to provided(1, 16), "height_scale" to providedFloat(0.0f, 20.0f), "max_column_radius_to_cave_height_ratio" to floats(0.1f, 1.0f),
                "stalactite_bluntness" to providedFloat(0.1f, 10.0f), "stalagmite_bluntness" to providedFloat(0.1f, 10.0f), "wind_speed" to providedFloat(0.0f, 2.0f), "min_radius_for_wind" to ints(0, 100), "min_bluntness_for_wind" to floats(0.0f, 5.0f),
            )

            "multiface_growth" -> fields(
                value, "block" to { raw -> require(identifier(raw) in SPREADING) { "Not a spreading block: $raw" } }, "search_range?" to ints(1, 64),
                "can_place_on_floor?" to flag, "can_place_on_ceiling?" to flag, "can_place_on_wall?" to flag, "chance_of_spreading?" to chance, "can_be_placed_on" to blocks,
            )

            "netherrack_replace_blobs" -> fields(value, "target" to blockState, "state" to blockState, "radius" to provided(0, 12))
            "ore", "scattered_ore" -> fields(value, "targets" to ores, "size" to ints(0, 64), "discard_chance_on_air_exposure" to chance)
            "overlay", "sequence", "simple_random_selector" -> fields(value, "features" to placedSet)
            "projected_random_patchy_square" -> fields(value, "block" to provider, "project_through" to ::predicate, "size" to provided(1, 16), "max_projection_height" to ints(0))
            "random_boolean_selector" -> fields(value, "feature_true" to placed, "feature_false" to placed)
            "random_neighbor_spread" -> fields(value, "block" to provider, "accepted_neighbors" to blocks, "can_replace" to ::predicate, "attempts" to provided(1, 3000), "xz_offset" to provided(-16, 16), "y_offset" to provided(-16, 16))
            "random_selector" -> fields(value, "features" to each(record("feature" to placed, "chance" to chance)), "default" to placed)
            "replace_single_block" -> fields(value, "targets" to ores)
            "root_system" -> fields(
                value, "feature" to placed, "required_vertical_space_for_tree" to ints(1, 64), "level_test_distance" to ints(0, 16), "max_level_deviation" to ints(0, 64), "root_radius" to ints(1, 64), "root_replaceable" to blocks, "root_state_provider" to provider,
                "root_placement_attempts" to ints(1, 256), "root_column_max_height" to ints(1, 4096), "hanging_root_radius" to ints(1, 64), "hanging_roots_vertical_span" to ints(1, 16), "hanging_root_state_provider" to provider,
                "hanging_root_placement_attempts" to ints(1, 256), "allowed_vertical_water_for_tree" to ints(1, 64), "allowed_tree_position" to ::predicate,
            )

            "sculk_patch" -> fields(value, "charge_count" to ints(1, 32), "amount_per_charge" to ints(1, 500), "spread_attempts" to ints(1, 64), "growth_rounds" to ints(0, 8), "spread_rounds" to ints(0, 8))
            "simple_block" -> fields(value, "to_place" to provider, "schedule_tick?" to flag)
            "single_block_pillar" -> fields(value, "block" to provider, "can_replace?" to ::predicate, "direction" to vertical, "chance_to_continue?" to chance, "cap_feature?" to placed)
            "speleothem" -> fields(value, "base_block" to blockState, "pointed_block" to blockState, "replaceable_blocks" to blocks, "chance_of_taller_generation?" to chance, "chance_of_directional_spread?" to chance, "chance_of_spread_radius2?" to chance, "chance_of_spread_radius3?" to chance)
            "speleothem_cluster" -> fields(
                value, "base_block" to blockState, "pointed_block" to blockState, "replaceable_blocks" to blocks, "floor_to_ceiling_search_range" to ints(1, 512), "height" to provided(1, 128), "radius" to provided(1, 128),
                "max_stalagmite_stalactite_height_diff" to ints(0, 64), "height_deviation" to ints(1, 64), "speleothem_block_layer_thickness" to provided(0, 128), "density" to providedFloat(0.0f, 2.0f), "wetness" to providedFloat(0.0f, 2.0f),
                "chance_of_speleothem_at_max_distance_from_center" to chance, "max_distance_from_edge_affecting_chance_of_speleothem" to ints(1, 64), "max_distance_from_center_affecting_height_bias" to ints(1, 64),
                "placement_options?" to record("placement_mode" to name("floor_and_ceiling", "floor_only", "ceiling_only"), "base_block_transformer" to name("none", "set_attached"), "allow_water_placement" to flag),
            )

            "spike" -> fields(value, "state" to blockState, "can_place_on" to ::predicate, "can_replace" to ::predicate)
            "spring_feature" -> fields(value, "state" to record("id" to reference("fluid")), "requires_block_below?" to flag, "rock_count?" to integer, "hole_count?" to integer, "valid_blocks" to blocks)
            "stepped_column_cluster" -> fields(value, "block" to provider, "continue_through" to ::predicate, "can_replace" to ::predicate, "cannot_place_on" to blocks, "cluster_reach" to provided(0, 13), "column_count" to provided(1, 150), "column_reach" to provided(0, 3), "height" to provided(1, 10))
            "template" -> fields(value, "templates" to weighted(record("id" to id, "rotations?" to each(name("none", "clockwise_90", "180", "counterclockwise_90")))), "processors?" to processors)
            // an unreadable ignore_vines takes its default
            "tree" -> fields(
                value, "trunk_provider" to provider, "trunk_placer" to ::trunk, "foliage_provider" to provider, "foliage_placer" to ::foliage, "root_placer?" to ::roots, "minimum_size" to ::minimumSize,
                "decorators" to decorators, "below_trunk_provider" to provider,
            )

            "underwater_magma" -> fields(value, "floor_search_range" to ints(0, 512), "placement_radius_around_floor" to ints(0, 64), "placement_probability_per_valid_position" to chance)
            "vegetation_patch", "waterlogged_vegetation_patch" -> fields(
                value, "replaceable" to blocks, "ground_state" to provider, "vegetation_feature" to placed, "surface" to name("ceiling", "floor"), "depth" to provided(1, 128), "extra_bottom_block_chance" to chance, "vertical_range" to ints(1, 256),
                "vegetation_chance" to chance, "xz_radius" to provided(), "extra_edge_column_chance" to chance,
            )

            "weighted_random_selector" -> fields(value, "features" to weighted(placed))
            else -> fail("Unknown feature type $type")
        }
    }

    private companion object {
        val PROVIDERS = minecraft("worldgen/block_state_provider")
        val ANCHORS = setOf("absolute", "above_bottom", "below_top", "relative_to_sea_level")
        val SPREADING = setOf("minecraft:glow_lichen", "minecraft:sculk_vein")
    }
}
