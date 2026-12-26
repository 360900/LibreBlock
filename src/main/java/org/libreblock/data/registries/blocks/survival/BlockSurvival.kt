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

package org.libreblock.data.registries.blocks.survival

import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.registries.blocks.flags.BlockFlags
import org.libreblock.data.registries.blocks.flags.FaceShape
import org.libreblock.data.registries.blocks.flags.FluidContent
import org.libreblock.data.registries.blocks.flags.FluidKind
import org.libreblock.data.registries.blocks.flags.StateFlags
import org.libreblock.data.registries.blocks.shapes.BlockShapes
import org.libreblock.data.registries.blocks.shapes.ShapeContext
import org.libreblock.data.registries.blocks.shapes.shapeProperties
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.isAir
import org.libreblock.data.registries.blocks.state.manager.PropertyStateManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.world.World
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtil.isLegacySolid
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.TagManager
import kotlin.math.max
import kotlin.math.min

/** Whether a block state can stay at a position, see spec `block/survival`. */
object BlockSurvival {
    const val SCAFFOLDING_LIMIT = 7
    private const val CROP_LIGHT = 8
    private const val LOW = 7.0 / 16.0
    private const val HIGH = 9.0 / 16.0
    private const val RIM = 2.0 / 16.0
    private val RING = listOf(FaceShape.Rect(0.0, 0.0, RIM, 1.0), FaceShape.Rect(1.0 - RIM, 0.0, 1.0, 1.0), FaceShape.Rect(0.0, 0.0, 1.0, RIM), FaceShape.Rect(0.0, 1.0 - RIM, 1.0, 1.0))
    private val HORIZONTAL = arrayOf(Directions.NORTH, Directions.EAST, Directions.SOUTH, Directions.WEST)
    private val FIRE_FACES = arrayOf(Directions.NORTH, Directions.EAST, Directions.SOUTH, Directions.WEST, Directions.UP)
    private val LIQUIDS = setOf("water", "lava", "bubble_column")
    private val SAPLINGS = listOf("oak", "spruce", "birch", "jungle", "acacia", "cherry", "dark_oak", "pale_oak", "poplar").map { "${it}_sapling" }
    private val DOUBLE_FLOWERS = setOf("sunflower", "lilac", "rose_bush", "peony", "tall_grass", "large_fern", "pitcher_plant")
    val UPPER_HALVES = DOUBLE_FLOWERS + setOf("tall_seagrass", "small_dripleaf", "pitcher_crop")
    private val VEGETATION = SAPLINGS + DOUBLE_FLOWERS + listOf(
        "dandelion", "golden_dandelion", "torchflower", "poppy", "blue_orchid", "allium", "azure_bluet", "red_tulip", "orange_tulip", "white_tulip", "pink_tulip",
        "oxeye_daisy", "cornflower", "lily_of_the_valley", "open_eyeblossom", "closed_eyeblossom", "short_grass", "fern", "bush", "red_shrub", "firefly_bush",
        "sweet_berry_bush", "pink_petals", "wildflowers",
    )
    private val CROPS = setOf("wheat", "carrots", "potatoes", "beetroots", "torchflower_crop", "pitcher_crop")
    private val SOILS: Map<String, String> = buildMap {
        for (plant in VEGETATION) put(plant, "supports_vegetation")
        put("wither_rose", "supports_wither_rose")
        for (plant in listOf("dead_bush", "short_dry_grass", "tall_dry_grass")) put(plant, "supports_dry_vegetation")
        for (plant in CROPS) put(plant, "supports_crops")
        put("pumpkin_stem", "supports_pumpkin_stem"); put("attached_pumpkin_stem", "supports_pumpkin_stem")
        put("melon_stem", "supports_melon_stem"); put("attached_melon_stem", "supports_melon_stem")
        for (plant in listOf("nether_wart", "nether_sprouts", "warped_roots", "crimson_roots", "warped_fungus", "crimson_fungus")) put(plant, "supports_$plant")
        put("azalea", "supports_azalea"); put("flowering_azalea", "supports_azalea")
    }
    internal val GROWING_UP = mapOf("kelp" to "kelp", "kelp_plant" to "kelp", "twisting_vines" to "twisting_vines", "twisting_vines_plant" to "twisting_vines")
    internal val GROWING_DOWN = mapOf("weeping_vines" to "weeping_vines", "weeping_vines_plant" to "weeping_vines", "cave_vines" to "cave_vines", "cave_vines_plant" to "cave_vines")
    private val STANDING_TORCHES = setOf("torch", "soul_torch", "copper_torch", "redstone_torch")
    private val WALL_ATTACHED = setOf("wall_torch", "soul_wall_torch", "copper_wall_torch", "redstone_wall_torch", "ladder", "tripwire_hook", "shelf_mushroom", "amethyst_cluster", "large_amethyst_bud", "medium_amethyst_bud", "small_amethyst_bud", "ice_crystal")
    private val RAILS = setOf("rail", "powered_rail", "detector_rail", "activator_rail")
    private val SPELEOTHEMS = setOf("pointed_dripstone", "sulfur_spike", "icicle")
    internal val MULTIFACE = setOf("glow_lichen", "sculk_vein", "resin_clump")
    private val ANY_SIDE = setOf("mangrove_propagule", "seagrass", "lily_pad", "frogspawn", "cactus_flower", "brown_mushroom", "red_mushroom", "sea_pickle", "leaf_litter", "bamboo_sapling", "snow")
    internal val STEM_FRUITS = mapOf("attached_pumpkin_stem" to ("pumpkin_stem" to "pumpkin"), "attached_melon_stem" to ("melon_stem" to "melon"))
    private val DYNAMIC = setOf("moving_piston", "scaffolding", "powder_snow", "bamboo", "pointed_dripstone", "sulfur_spike", "icicle")

    /** What survival reads of the client level; a null state is air. */
    interface Level {
        val registries: Registries
        val tags: TagManager?
        operator fun get(position: BlockPosition): BlockState?

        /** Max(block light, sky light) without darkening (light/engine 6.4). */
        fun rawLight(position: BlockPosition): Int

        /** The block entity data a dynamic shape at [position] reads (block/shapes R5 and R12). */
        fun shapeContext(position: BlockPosition): ShapeContext = ShapeContext.EMPTY

        /** The block entity at [position], when the level has one. */
        fun blockEntity(position: BlockPosition): BlockEntity? = null
    }

    /** The client level of [world]. */
    open class WorldLevel(val world: World) : Level {
        override val registries get() = world.session.registries
        override val tags: TagManager? get() = world.session.tags
        override fun get(position: BlockPosition): BlockState? {
            if (!world.isValidPosition(position)) return registries.block[minecraft("void_air")]?.states?.default
            if (world.chunks[position.chunkPosition] == null) return registries.block[minecraft("void_air")]?.states?.default
            return world[position]
        }
        override fun rawLight(position: BlockPosition) = world.getLight(position).let { max(it.block, it.sky) }
        override fun shapeContext(position: BlockPosition) = context(blockEntity(position))
        override fun blockEntity(position: BlockPosition) = world.getBlockEntity(position)
    }

    fun context(entity: BlockEntity?, movingDirection: Directions? = null): ShapeContext = ShapeContext.EMPTY.with(entity, movingDirection?.name?.lowercase())

    /** Whether [state] conducts redstone at [position]; a shulker box conducts only while its lid is fully closed. */
    fun Level.conductor(state: BlockState?, position: BlockPosition): Boolean {
        val flags = state?.stateFlags ?: return false
        return flags.conductor && (flags.rule != StateFlags.Rule.SHULKER || shapeContext(position).lid == 0.0)
    }

    /** Whether [state] can stay at [position] (Rules, statements 20 to 63). */
    fun survives(level: Level, position: BlockPosition, state: BlockState): Boolean = with(level) {
        val id = state.block.identifier
        if (id.namespace != "minecraft") return true
        val path = id.path
        val below = position + Directions.DOWN
        val above = position + Directions.UP
        val b = this[below]
        val half = state.value("half")
        if (path in UPPER_HALVES && half == "upper") return b?.block == state.block && b.value("half") == "lower"
        SOILS[path]?.let { return has(it, b) && (path !in CROPS || rawLight(position) >= CROP_LIGHT) }
        GROWING_UP[path]?.let { plant ->
            if (plant == "kelp" && has("cannot_support_kelp", b)) return false
            return GROWING_UP[b.path()] == plant || sturdy(below, Directions.UP)
        }
        GROWING_DOWN[path]?.let { return GROWING_DOWN[this[above].path()] == it || sturdy(above, Directions.DOWN) }
        return when {
            path == "seagrass" -> seagrass(below)
            path == "tall_seagrass" -> seagrass(below) && fluid(position).let { fluidIn("water", it) && it.level == 8 }
            path == "small_dripleaf" -> has("supports_small_dripleaf", b) || (fluid(position).let { it.kind == FluidKind.WATER && it.source } && has("supports_vegetation", b))
            path == "lily_pad" || path == "frogspawn" -> {
                val tag = if (path == "lily_pad") "supports_lily_pad" else "supports_frogspawn"
                (fluid(below).let { it.source && fluidIn(tag, it) } || has(tag, b)) && fluid(position).empty
            }

            path == "cactus_flower" -> has("support_override_cactus_flower", b) || centreSturdy(below, Directions.UP)
            path == "brown_mushroom" || path == "red_mushroom" -> centreSupport(below, Directions.UP)
            path == "sea_pickle" -> !face(collision(below), Directions.UP).empty || sturdy(below, Directions.UP)
            path == "leaf_litter" -> sturdy(below, Directions.UP)
            path == "mangrove_propagule" -> if (state.value("hanging") == "true") has("supports_hanging_mangrove_propagule", this[above]) else has("supports_mangrove_propagule", b)
            path == "sugar_cane" -> b.path() == "sugar_cane" || (has("supports_sugar_cane", b) && HORIZONTAL.any { (below + it).let { side -> fluidIn("supports_sugar_cane_adjacently", fluid(side)) || has("supports_sugar_cane_adjacently", this[side]) } })
            path == "cactus" -> HORIZONTAL.none { (position + it).let { side -> this[side].isLegacySolid() || fluidIn("lava", fluid(side)) } } &&
                (b.path() == "cactus" || has("supports_cactus", b)) && this[above].path() !in LIQUIDS

            path == "bamboo" || path == "bamboo_sapling" -> has("supports_bamboo", b)
            path == "big_dripleaf" -> b.path() == "big_dripleaf" || b.path() == "big_dripleaf_stem" || has("supports_big_dripleaf", b)
            path == "big_dripleaf_stem" -> (b.path() == "big_dripleaf_stem" || has("supports_big_dripleaf", b)) && this[above].path().let { it == "big_dripleaf_stem" || it == "big_dripleaf" }
            path == "hanging_roots" -> sturdy(above, Directions.DOWN)
            path == "spore_blossom" -> centreSupport(above, Directions.DOWN) && !fluidIn("water", fluid(position))
            path == "pale_hanging_moss" -> attachable(above, Directions.DOWN) || this[above].path() == "pale_hanging_moss"
            path == "vine" -> vine(position, state) != null
            path in MULTIFACE -> Directions.VALUES.any { state.value(it.lowerName()) == "true" } && Directions.VALUES.all { state.value(it.lowerName()) != "true" || attachable(position + it, it.inverted) }
            path.endsWith("_coral_wall_fan") || path in WALL_ATTACHED -> behindSturdy(position, state)
            path.endsWith("_coral_fan") || path.endsWith("_coral") -> sturdy(below, Directions.UP)
            path == "chorus_plant" -> chorusPlant(position)
            path == "chorus_flower" -> chorusFlower(position)
            path == "cocoa" -> has("supports_cocoa", this[position + state.facing()])
            path in STANDING_TORCHES -> centreSupport(below, Directions.UP)
            path == "lantern" || path == "soul_lantern" || path.endsWith("copper_lantern") -> if (state.value("hanging") == "true") centreSupport(above, Directions.DOWN) else centreSupport(below, Directions.UP)
            path.endsWith("_wall_hanging_sign") -> true
            path.endsWith("_hanging_sign") -> centreSturdy(above, Directions.DOWN)
            path.endsWith("_wall_sign") || path.endsWith("_wall_banner") -> this[position + state.facing().inverted].isLegacySolid()
            path.endsWith("_sign") || path.endsWith("_banner") -> b.isLegacySolid()
            path.endsWith("_button") || path == "lever" -> when (state.value("face")) {
                "floor" -> sturdy(below, Directions.UP)
                "ceiling" -> sturdy(above, Directions.DOWN)
                else -> behindSturdy(position, state)
            }

            path.endsWith("_pressure_plate") -> rigid(below) || centreSupport(below, Directions.UP)
            path in RAILS || path == "repeater" || path == "comparator" -> rigid(below)
            path == "redstone_wire" -> sturdy(below, Directions.UP) || b.path() == "hopper"
            path.endsWith("_door") -> if (half == "upper") b?.block == state.block else sturdy(below, Directions.UP)
            path == "pale_moss_carpet" -> if (state.value("bottom") == "true") !b.isAir() else b.path() == "pale_moss_carpet" && b.value("bottom") == "true"
            path.endsWith("_carpet") -> !b.isAir()
            path == "snow" -> when {
                has("cannot_support_snow_layer", b) -> false
                has("support_override_snow_layer", b) -> true
                else -> face(collision(below), Directions.UP).isFull || (b.path() == "snow" && b.value("layers") == "8")
            }

            path == "bell" -> when (state.value("attachment")) {
                "floor" -> sturdy(below, Directions.UP)
                "ceiling" -> centreSupport(above, Directions.DOWN)
                else -> state.facing().let { sturdy(position + it, it.inverted) }
            }

            path == "candle" || path.endsWith("_candle") -> centreSupport(below, Directions.UP)
            path == "cake" || path == "candle_cake" || path.endsWith("_candle_cake") -> b.isLegacySolid()
            path in SPELEOTHEMS -> {
                val tip = if (state.value("vertical_direction") == "down") Directions.DOWN else Directions.UP
                val base = position + tip.inverted
                val at = this[base]
                sturdy(base, tip) || (at?.block == state.block && has("speleothems", at) && at.value("vertical_direction") == state.value("vertical_direction"))
            }

            path == "scaffolding" -> scaffoldingDistance(this, position) < SCAFFOLDING_LIMIT
            path == "fire" -> sturdy(below, Directions.UP) || Directions.VALUES.any { flammable(this[position + it]) }
            path == "soul_fire" -> has("soul_fire_base_blocks", b)
            path == "farmland" -> this[above].let { !it.isLegacySolid() || has("maintains_farmland", it) }
            path == "dirt_path" -> this[above].let { !it.isLegacySolid() || it.path().endsWith("_fence_gate") }
            path == "bubble_column" -> b.path() == "bubble_column" || has("enables_bubble_column_push_up", b) || has("enables_bubble_column_drag_down", b)
            path == "piston_head" -> pistonBase(position, state)
            else -> true
        }
    }

    /** The scaffolding distance at [position] (statement 59). */
    fun scaffoldingDistance(level: Level, position: BlockPosition): Int = with(level) {
        val below = position + Directions.DOWN
        val b = this[below]
        var distance = when {
            b.path() == "scaffolding" -> b.distance()
            sturdy(below, Directions.UP) -> return 0
            else -> SCAFFOLDING_LIMIT
        }
        for (side in HORIZONTAL) {
            val neighbour = this[position + side]
            if (neighbour.path() == "scaffolding") distance = min(distance, neighbour.distance() + 1)
        }
        return distance
    }

    /** The fire that flint and steel or a fire charge places at [position], or null. */
    fun fire(level: Level, position: BlockPosition): BlockState? = with(level) {
        if (!this[position].isAir()) return null
        if (has("soul_fire_base_blocks", this[position + Directions.DOWN])) return registries.block[minecraft("soul_fire")]?.states?.default
        val state = registries.block[minecraft("fire")]?.states?.default ?: return null
        if (!survives(level, position, state)) return null
        return withFireFaces(position, state)
    }

    /** Derives ordinary fire's attachments while preserving its age. */
    internal fun Level.withFireFaces(position: BlockPosition, state: BlockState): BlockState {
        val below = position + Directions.DOWN
        val grounded = flammable(this[below]) || sturdy(below, Directions.UP)
        return FIRE_FACES.fold(state) { next, face ->
            next.with(face.lowerName(), !grounded && flammable(this[position + face])) ?: next
        }
    }

    /** The wall form of a standing-and-wall item's block with its attachment direction (statement 65), or null. */
    fun wallForm(registries: Registries, standing: BlockState): Pair<BlockState, Directions>? {
        val id = standing.block.identifier
        if (id.namespace != "minecraft") return null
        val path = id.path
        val (wall, attachment) = when {
            path in STANDING_TORCHES -> path.replace("torch", "wall_torch") to Directions.DOWN
            path.endsWith("_coral_fan") -> path.replace("_coral_fan", "_coral_wall_fan") to Directions.DOWN
            path.endsWith("_hanging_sign") && !path.endsWith("_wall_hanging_sign") -> path.replace("_hanging_sign", "_wall_hanging_sign") to Directions.UP
            path.endsWith("_sign") && !path.endsWith("_wall_sign") -> path.replace("_sign", "_wall_sign") to Directions.DOWN
            path.endsWith("_banner") && !path.endsWith("_wall_banner") -> path.replace("_banner", "_wall_banner") to Directions.DOWN
            path.endsWith("_skull") && !path.endsWith("_wall_skull") -> path.replace("_skull", "_wall_skull") to Directions.DOWN
            path.endsWith("_head") && !path.endsWith("_wall_head") && path != "piston_head" -> path.replace("_head", "_wall_head") to Directions.DOWN
            else -> return null
        }
        return (registries.block[minecraft(wall)]?.states?.default ?: return null) to attachment
    }

    internal fun Level.hangingAttach(position: BlockPosition, state: BlockState): Boolean {
        val facing = state.facing()
        return listOf(clockwise(facing), clockwise(facing).inverted).any { side ->
            val neighbour = this[position + side]
            if (has("wall_hanging_signs", neighbour)) neighbour!!.facing().axis == facing.axis else sturdy(position + side, side.inverted)
        }
    }

    /** Whether a neighbour shape update from [from] re-tests the survival of [state] and gives air on a failure (Rules table, Re-test column, "air from"). */
    internal fun retested(state: BlockState, from: Directions): Boolean {
        val path = state.path()
        val below = from == Directions.DOWN
        val above = from == Directions.UP
        val behind = from == state.facing().inverted
        return when {
            path == "pitcher_crop" -> below || (state.value("half") != "upper" && (state.value("age")?.toIntOrNull() ?: 0) < 3)
            path in UPPER_HALVES || path == "big_dripleaf" -> below
            path in SOILS || path in ANY_SIDE || path.endsWith("_carpet") -> true
            path == "hanging_roots" || path == "spore_blossom" -> above
            path.endsWith("_coral_wall_fan") || path in WALL_ATTACHED || path == "piston_head" -> behind
            path.endsWith("_coral_fan") || path.endsWith("_coral") || path in STANDING_TORCHES || path.endsWith("_pressure_plate") || path == "repeater" || path == "comparator" -> below
            path == "cocoa" -> from == state.facing()
            path == "lantern" || path == "soul_lantern" || path.endsWith("copper_lantern") -> if (state.value("hanging") == "true") above else below
            path.endsWith("_wall_hanging_sign") -> false
            path.endsWith("_hanging_sign") -> above
            path.endsWith("_wall_sign") || path.endsWith("_wall_banner") -> behind
            path.endsWith("_sign") || path.endsWith("_banner") -> below
            path.endsWith("_button") || path == "lever" -> when (state.value("face")) {
                "floor" -> below
                "ceiling" -> above
                else -> behind
            }

            path.endsWith("_door") -> below && state.value("half") != "upper"
            path == "cake" || path.endsWith("candle_cake") -> below
            else -> false
        }
    }

    /** The faces of the vine [state] that stay attached (statement 38), null when none does. */
    internal fun Level.vine(position: BlockPosition, state: BlockState): BlockState? {
        val above = this[position + Directions.UP]
        var next = state
        for (direction in arrayOf(Directions.UP) + HORIZONTAL) {
            val name = direction.lowerName()
            if (state.value(name) != "true") continue
            val kept = (if (direction == Directions.UP) attachable(position + direction, Directions.UP) else attachable(position + direction, direction.inverted)) || (direction != Directions.UP && above.path() == "vine" && above.value(name) == "true")
            if (!kept) next = next.with(name, false) ?: return null
        }
        return next.takeIf { kept -> (arrayOf(Directions.UP) + HORIZONTAL).any { kept.value(it.lowerName()) == "true" } }
    }

    private fun Level.chorusPlant(position: BlockPosition): Boolean {
        val capped = !this[position + Directions.UP].isAir() && !this[position + Directions.DOWN].isAir()
        val sides = HORIZONTAL.map { position + it }.filter { this[it].path() == "chorus_plant" }
        if (sides.isNotEmpty() && capped) return false
        if (sides.any { chorusBase(this[it + Directions.DOWN], "supports_chorus_plant") }) return true
        return chorusBase(this[position + Directions.DOWN], "supports_chorus_plant")
    }

    private fun Level.chorusFlower(position: BlockPosition): Boolean {
        val b = this[position + Directions.DOWN]
        if (chorusBase(b, "supports_chorus_flower")) return true
        val sides = HORIZONTAL.map { this[position + it] }
        return b.isAir() && sides.count { it.path() == "chorus_plant" } == 1 && sides.count { it.isAir() } == 3
    }

    private fun Level.chorusBase(state: BlockState?, tag: String) = state.path() == "chorus_plant" || has(tag, state)

    private fun Level.pistonBase(position: BlockPosition, state: BlockState): Boolean {
        val facing = state.facing()
        val base = this[position + facing.inverted] ?: return false
        return when (base.path()) {
            "piston" -> state.value("type") == "normal" && base.value("extended") == "true" && base.facing() == facing
            "sticky_piston" -> state.value("type") == "sticky" && base.value("extended") == "true" && base.facing() == facing
            "moving_piston" -> base.facing() == facing
            else -> false
        }
    }

    private fun Level.seagrass(below: BlockPosition) = sturdy(below, Directions.UP) && !has("cannot_support_seagrass", this[below])

    private fun Level.behindSturdy(position: BlockPosition, state: BlockState) = state.facing().let { sturdy(position + it.inverted, it) }

    internal fun Level.has(tag: String, state: BlockState?) = tags?.isIn(MinecraftTagTypes.BLOCK, minecraft(tag), state?.block ?: registries.block[minecraft("air")]) == true

    internal fun Level.fluid(position: BlockPosition): FluidContent = this[position]?.stateFlags?.fluid ?: FluidContent.EMPTY

    internal fun Level.fluidIn(tag: String, fluid: FluidContent): Boolean {
        val id = when (fluid.kind) {
            FluidKind.NONE -> return false
            FluidKind.WATER -> minecraft("water")
            FluidKind.LAVA -> minecraft("lava")
            FluidKind.OTHER -> fluid.fluid ?: return false
        }
        return tags?.isIn(MinecraftTagTypes.FLUID, minecraft(tag), registries.fluid[id]) == true
    }

    internal fun Level.flammable(state: BlockState?): Boolean {
        if (state == null) return false
        return (BlockFlags[state.block.identifier]?.fireOdds(state.shapeProperties())?.first ?: 0) > 0
    }

    private fun Level.entityContext(position: BlockPosition, state: BlockState): ShapeContext {
        val path = state.block.identifier.path
        return if (path == "moving_piston" || path.endsWith("shulker_box")) shapeContext(position) else ShapeContext.EMPTY
    }

    internal fun Level.support(position: BlockPosition): Shape? = support(this[position], position)

    /** The support shape of [state] evaluated at [position]. */
    internal fun Level.support(state: BlockState?, position: BlockPosition): Shape? {
        val shape = BlockShapes[state?.block?.identifier ?: return null] ?: return null
        if (!dynamic(state)) return shape.support(state.shapeProperties())
        return shape.support(state.shapeProperties(), position, entityContext(position, state), offset = true)
    }

    internal fun Level.collision(position: BlockPosition): Shape? {
        val state = this[position] ?: return null
        val shape = BlockShapes[state.block.identifier] ?: return null
        return shape.collision(state.shapeProperties(), position, entityContext(position, state))
    }

    private fun dynamic(state: BlockState) = state.block.identifier.path.let { it in DYNAMIC || it.endsWith("shulker_box") }

    internal fun face(shape: Shape?, direction: Directions) = FaceShape.of(shape, direction.lowerName())

    internal fun Level.sturdy(position: BlockPosition, direction: Directions) = face(support(position), direction).isFull

    /** Sturdiness of [state] toward [direction], evaluated at [position]. */
    internal fun Level.sturdy(state: BlockState?, position: BlockPosition, direction: Directions) = face(support(state, position), direction).isFull

    internal fun Level.centreSturdy(position: BlockPosition, direction: Directions) = face(support(position), direction).covers(LOW, LOW, HIGH, HIGH)

    internal fun Level.centreSupport(position: BlockPosition, direction: Directions) = !(direction == Directions.DOWN && has("unstable_bottom_center", this[position])) && centreSturdy(position, direction)

    private fun Level.rigid(position: BlockPosition) = face(support(position), Directions.UP).let { face -> RING.all { face.covers(it.u1, it.v1, it.u2, it.v2) } }

    internal fun Level.attachable(position: BlockPosition, direction: Directions) = sturdy(position, direction) || face(collision(position), direction).isFull

    internal fun BlockState?.path(): String = this?.block?.identifier?.let { if (it.namespace == "minecraft") it.path else it.toString() } ?: "air"

    private fun BlockState?.distance() = this?.value("distance")?.toIntOrNull() ?: SCAFFOLDING_LIMIT

    internal fun BlockState.facing(): Directions = properties.entries.firstOrNull { it.key.name == "facing" }?.value as? Directions ?: Directions.NORTH

    internal fun Directions.lowerName() = name.lowercase()

    internal fun clockwise(direction: Directions) = when (direction) {
        Directions.NORTH -> Directions.EAST
        Directions.EAST -> Directions.SOUTH
        Directions.SOUTH -> Directions.WEST
        Directions.WEST -> Directions.NORTH
        else -> direction
    }

    /** The serialized value of the property [name], or null when the state has none. */
    internal fun BlockState?.value(name: String): String? {
        val state = this ?: return null
        val (property, value) = state.properties.entries.firstOrNull { it.key.name == name } ?: return null
        return (state.block.states as? PropertyStateManager)?.name(property, value) ?: value.toString().lowercase()
    }

    /** This state with the property [name] set to the value serialized as [value], or null when it has no such property or value. */
    fun BlockState.with(name: String, value: Any): BlockState? {
        val property = properties.keys.firstOrNull { it.name == name } ?: return null
        val resolved = (block.states as? PropertyStateManager)?.value(property, value.toString().lowercase()) ?: return null
        return runCatching { withProperties(property to resolved) }.getOrNull()
    }
}
