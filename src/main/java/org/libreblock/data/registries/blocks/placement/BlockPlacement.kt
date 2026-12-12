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

package org.libreblock.data.registries.blocks.placement

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.Axes
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.ComparatorBlockEntity
import org.libreblock.data.entities.block.container.ContainerBlockEntity
import org.libreblock.data.registries.blocks.flags.FluidKind
import org.libreblock.data.registries.blocks.shapes.BlockShapes
import org.libreblock.data.registries.blocks.shapes.shapeProperties
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.survival.BlockSurvival
import org.libreblock.data.registries.blocks.survival.BlockSurvival.with
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.world.World
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.interaction.InteractionComponents
import org.libreblock.input.interaction.InteractionMath
import kotlin.math.max
import kotlin.math.min

/** The block state a client predicts for a block item placement, see spec `block/placement-state`. */
object BlockPlacement {
    private const val HIGH = 0.5
    private const val SEGMENT = 0.044444446f
    private const val SCAFFOLDING_WALK = 7
    private const val TRIPWIRE_SCAN = 41
    private val HORIZONTAL = arrayOf(Directions.NORTH, Directions.EAST, Directions.SOUTH, Directions.WEST)
    private val SIGNAL_ORDER = arrayOf(Directions.DOWN, Directions.UP, Directions.NORTH, Directions.SOUTH, Directions.WEST, Directions.EAST)
    private val REPLACEABLE = setOf(
        "air", "cave_air", "void_air", "water", "lava", "bubble_column", "short_grass", "fern", "dead_bush", "bush", "red_shrub", "short_dry_grass", "tall_dry_grass",
        "seagrass", "tall_seagrass", "tall_grass", "large_fern", "fire", "soul_fire", "snow", "vine", "glow_lichen", "resin_clump", "light", "structure_void",
        "warped_roots", "nether_sprouts", "crimson_roots", "leaf_litter", "hanging_roots",
    )
    private val PLANT_BODIES = setOf("kelp_plant", "weeping_vines_plant", "twisting_vines_plant", "cave_vines_plant")
    private val MULTIFACE = setOf("glow_lichen", "sculk_vein", "resin_clump")
    internal val SPELEOTHEMS = setOf("pointed_dripstone", "sulfur_spike", "icicle")
    private val OPERATOR = setOf("command_block", "repeating_command_block", "chain_command_block", "structure_block", "jigsaw", "test_block", "test_instance_block")
    private val FACING_PLAYER = setOf(
        "furnace", "blast_furnace", "smoker", "loom", "stonecutter", "beehive", "bee_nest", "carved_pumpkin", "jack_o_lantern", "chiseled_bookshelf", "vault",
        "repeater", "comparator", "end_portal_frame", "ender_chest", "dried_ghast", "lectern",
    )
    private val FROM_LOOK = setOf("dispenser", "dropper", "barrel", "piston", "sticky_piston", "command_block", "repeating_command_block", "chain_command_block")
    private val CLUSTERS = setOf("amethyst_cluster", "large_amethyst_bud", "medium_amethyst_bud", "small_amethyst_bud", "ice_crystal")
    private val WALL_SEARCH = setOf("wall_torch", "soul_wall_torch", "copper_wall_torch", "ladder", "tripwire_hook", "shelf_mushroom")
    private val RAILS = setOf("rail", "powered_rail", "detector_rail", "activator_rail")
    private val TALL_PLANTS = setOf("sunflower", "lilac", "rose_bush", "peony", "tall_grass", "large_fern")
    private val DOUBLE_PLANTS = TALL_PLANTS + "pitcher_plant"
    internal val GROWING = mapOf("kelp" to Directions.UP, "twisting_vines" to Directions.UP, "weeping_vines" to Directions.DOWN, "cave_vines" to Directions.DOWN)
    internal val CORAL_BLOCKS = setOf("tube_coral_block", "brain_coral_block", "bubble_coral_block", "fire_coral_block", "horn_coral_block")
    internal val MUSHROOM_BLOCKS = setOf("brown_mushroom_block", "red_mushroom_block", "mushroom_stem")
    internal val SNOWY = setOf("grass_block", "podzol", "mycelium")
    private val COPPER_STAGES = listOf("", "exposed_", "weathered_", "oxidized_")
    private val HEAD_INSTRUMENTS = mapOf("zombie" to "zombie", "skeleton" to "skeleton", "creeper" to "creeper", "dragon" to "dragon", "wither_skeleton" to "wither_skeleton", "piglin" to "piglin", "player" to "custom_head")
    private val SOURCES = setOf(
        "lever", "redstone_torch", "redstone_wall_torch", "redstone_block", "repeater", "comparator", "observer", "detector_rail", "daylight_detector", "tripwire_hook",
        "trapped_chest", "lectern", "jukebox", "target", "sculk_sensor", "calibrated_sculk_sensor",
    )

    /** What the placement rules read of the client level besides survival (statements 2, 10, 46.9, 47, 48.2, 51, 57). */
    interface Level : BlockSurvival.Level {
        /** The highest buildable y. */
        val maxY: Int
        fun hasContainer(position: BlockPosition): Boolean = false
        fun comparatorOutput(position: BlockPosition): Int = 0
        fun insideBorder(position: BlockPosition): Boolean = true
        fun creakingActive(position: BlockPosition): Boolean = false

        /** One bounded draw from the client level's shared random source. */
        fun random(bound: Int): Int = 0

        /** Moves every entity in the top sixteenth of [position] onto the block (statement 48.2). */
        fun lift(position: BlockPosition) = Unit
    }

    open class WorldLevel(world: World) : BlockSurvival.WorldLevel(world), Level {
        override val maxY get() = world.dimension.maxY
        override fun hasContainer(position: BlockPosition) = world.getBlockEntityOrNull(position) is ContainerBlockEntity
        override fun comparatorOutput(position: BlockPosition) = (world.getBlockEntityOrNull(position) as? ComparatorBlockEntity)?.outputSignal ?: 0
        override fun insideBorder(position: BlockPosition) = world.border.isInside(position)
        override fun creakingActive(position: BlockPosition) = world.environment.evaluateAtBlock(EnvironmentAttributes.CREAKING_ACTIVE, position)
        override fun random(bound: Int) = world.random.nextInt(bound)
        override fun lift(position: BlockPosition) {
            val top = position.y + 1.0
            for (entity in world.entities.toList()) {
                val box = entity.physics.aabb ?: continue
                if (box.max.x <= position.x || box.min.x >= position.x + 1 || box.max.z <= position.z || box.min.z >= position.z + 1) continue
                if (box.max.y <= top - 1.0 / 16.0 || box.min.y >= top) continue
                entity.physics.forceMove(Vec3d(0.0, top - box.min.y, 0.0))
            }
        }
    }

    /** The use context of statement 1; [item] is the held item's block, [operator] infinite materials with operator permission. */
    data class Context(
        val clicked: BlockPosition,
        val face: Directions,
        val hit: Vec3d,
        val inside: Boolean,
        val item: Block?,
        val stack: ItemStack?,
        val yaw: Float,
        val pitch: Float,
        val sneaking: Boolean,
        val operator: Boolean = false,
        val replacing: Boolean = false,
    ) {
        val position: BlockPosition get() = if (replacing) clicked else clicked + face
        val horizontal: Directions get() = InteractionMath.horizontal(yaw)
        val looking: Array<Directions> get() = InteractionMath.nearestLooking(pitch, yaw, if (replacing) null else face)
        val first: Directions get() = InteractionMath.nearestLooking(pitch, yaw)[0]
        val vertical: Directions get() = InteractionMath.nearestVertical(pitch)
        val high: Boolean get() = hit.y - position.y > HIGH

        /** Replaceability of block/properties for this context; [clickedPosition]: tested as the clicked block. */
        fun replaceable(state: BlockState?, clickedPosition: Boolean = replacing): Boolean = with(BlockSurvival) {
            if (state == null) return true
            val path = state.path()
            val own = item != null && item == state.block
            fun below(name: String, limit: Int) = !sneaking && own && (state.value(name)?.toIntOrNull() ?: limit) < limit
            val flag = path in REPLACEABLE && !own
            return when {
                path == "candle" || path.endsWith("_candle") -> below("candles", 4)
                path == "sea_pickle" -> below("pickles", 4)
                path == "turtle_egg" -> below("eggs", 4)
                path == "pink_petals" || path == "wildflowers" -> below("flower_amount", 4)
                path == "leaf_litter" -> below("segment_amount", 4) || flag
                path.endsWith("_slab") -> when {
                    state.value("type") == "double" || !own -> false
                    !clickedPosition -> true
                    else -> {
                        val high = hit.y - clicked.y > HIGH
                        val side = face.axis != Axes.Y
                        if (state.value("type") == "bottom") face == Directions.UP || (side && high) else face == Directions.DOWN || (side && !high)
                    }
                }

                path == "snow" -> {
                    val layers = state.value("layers")?.toIntOrNull() ?: 1
                    if (!own || layers >= 8) layers == 1 else !clickedPosition || face == Directions.UP
                }

                path == "vine" -> VINE_FACES.count { state.value(it.lowerName()) == "true" } < 5
                path in MULTIFACE -> !own || Directions.VALUES.any { state.value(it.lowerName()) != "true" }
                path == "scaffolding" -> own
                path == "pitcher_crop" || path in PLANT_BODIES -> false
                else -> flag
            }
        }
    }

    private val VINE_FACES = arrayOf(Directions.UP, Directions.NORTH, Directions.EAST, Directions.SOUTH, Directions.WEST)

    /** The context of statement 1 with R computed against [level]. */
    fun context(level: Level, clicked: BlockPosition, face: Directions, hit: Vec3d, inside: Boolean, item: Block?, stack: ItemStack?, yaw: Float, pitch: Float, sneaking: Boolean, operator: Boolean = false): Context {
        val context = Context(clicked, face, hit, inside, item, stack, yaw, pitch, sneaking, operator)
        return context.copy(replacing = context.replaceable(level[clicked], true))
    }

    /** Can place (combat/interaction 67): replacing, or the placement position is replaceable. */
    fun canPlace(level: Level, context: Context) = context.replacing || context.replaceable(level[context.position], false)

    /** The scaffolding item's context step (statement 64), or null. */
    fun scaffold(level: Level, context: Context): Context? = with(BlockSurvival) {
        val position = context.position
        if (level[position].path() != "scaffolding") return context.takeIf { BlockSurvival.scaffoldingDistance(level, position) < BlockSurvival.SCAFFOLDING_LIMIT }
        val direction = when {
            context.sneaking -> if (context.inside) context.face.inverted else context.face
            context.face == Directions.UP -> context.horizontal
            else -> Directions.UP
        }
        var at = position + direction
        var steps = 0
        while (steps < SCAFFOLDING_WALK) {
            val state = level[at]
            if (state.path() != "scaffolding") {
                if (!context.replaceable(state)) return null
                val hit = Vec3d(at.x + 0.5 + direction.x * 0.5, at.y + 0.5 + direction.y * 0.5, at.z + 0.5 + direction.z * 0.5)
                return context.copy(clicked = at, face = direction, hit = hit, inside = false, replacing = true)
            }
            at += direction
            if (direction.axis != Axes.Y) steps++
        }
        return null
    }

    /** Segment of an angle in degrees (statement 6). */
    fun segment(angle: Float): Int = Math.round(angle * SEGMENT) and 0x0F

    private fun segment(direction: Directions) = when (direction) {
        Directions.SOUTH -> 0
        Directions.WEST -> 4
        Directions.NORTH -> 8
        else -> 12
    }

    private fun clockwise(direction: Directions) = BlockSurvival.clockwise(direction)
    private fun counterClockwise(direction: Directions) = BlockSurvival.clockwise(direction).inverted

    /** The placement state of [default]'s block for [context], or null when the placement fails (statements 11 to 63, 65). */
    fun state(level: Level, context: Context, default: BlockState): BlockState? = with(BlockSurvival) {
        val id = default.block.identifier
        if (id.namespace != "minecraft") return default
        val path = id.path
        if (path in OPERATOR && !context.operator) return null
        val position = context.position
        val old = level[position]
        BlockSurvival.wallForm(level.registries, default)?.let { (wall, attachment) -> return standingOrWall(level, context, default, wall, attachment)?.let { level.water(it, old, position) } }
        return level.rule(context, default, path)?.let { level.water(it, old, position) }
    }

    /** Whether the placement state survives; scaffolding and standing-and-wall items skip the test (statements 64.4 and 70). */
    fun survives(level: Level, context: Context, state: BlockState): Boolean {
        val id = context.item?.identifier
        if (id == SCAFFOLDING) return true
        if (context.item != null && BlockSurvival.wallForm(level.registries, context.item.states.default) != null) return true
        return BlockSurvival.survives(level, context.position, state)
    }

    /** The write before the placement state of double-high items (statement 60), done without shape updates. */
    fun preWrite(level: Level, context: Context, state: BlockState): Pair<BlockPosition, BlockState?>? = with(BlockSurvival) {
        val path = state.path()
        if (!path.endsWith("_door") && path != "small_dripleaf" && path !in TALL_PLANTS) return null
        val above = context.position + Directions.UP
        val water = level.fluidIn("water", level.fluid(above))
        return above to if (water) level.default("water") else null
    }

    /** The writes of the placed reaction of [placed] at the placement position (statements 66 to 69). */
    fun reactions(level: Level, context: Context, placed: BlockState): List<Pair<BlockPosition, BlockState>> = with(BlockSurvival) {
        val position = context.position
        val path = placed.path()
        val above = position + Directions.UP
        return when {
            path.endsWith("_door") -> listOfNotNull(placed.with("half", "upper")?.let { above to it })
            path in DOUBLE_PLANTS -> listOfNotNull(placed.block.states.default.with("half", "upper")?.let { above to it })
            path.endsWith("_bed") -> listOfNotNull(placed.with("part", "head")?.let { position + placed.facing() to it })
            path == "tripwire_hook" -> level.tripwireHook(position, placed)
            path == "jukebox" -> {
                val data = (context.stack?.let { ItemData[it, "minecraft:block_entity_data"] } as? Map<*, *>)?.let { it["data"] as? Map<*, *> ?: it }
                if (data?.containsKey("RecordItem") == true) listOfNotNull(placed.with("has_record", true)?.let { position to it }) else emptyList()
            }

            else -> emptyList()
        }
    }

    private fun Level.tripwireHook(position: BlockPosition, placed: BlockState): List<Pair<BlockPosition, BlockState>> = with(BlockSurvival) {
        val facing = placed.facing()
        var attached = true
        var receiver = 0
        val recorded = arrayOfNulls<BlockState>(TRIPWIRE_SCAN + 1)
        var powered = false
        for (i in 1..TRIPWIRE_SCAN) {
            val state = this@tripwireHook[position + facing * i]
            if (state.path() == "tripwire_hook") {
                if (state!!.facing() == facing.inverted) receiver = i
                break
            }
            if (state.path() != "tripwire") {
                attached = false
                continue
            }
            powered = powered || (state.value("disarmed") != "true" && state.value("powered") == "true")
            recorded[i] = state
        }
        attached = attached && receiver > 1
        powered = powered && attached
        val writes = ArrayList<Pair<BlockPosition, BlockState>>()
        if (receiver > 0) placed.block.states.default.with("attached", attached)?.with("powered", powered)?.with("facing", facing.inverted)?.let { writes += position + facing * receiver to it }
        placed.with("attached", attached)?.with("powered", powered)?.with("facing", facing)?.let { writes += position to it }
        if (attached) for (i in 1 until receiver) {
            val state = recorded[i] ?: continue
            val at = position + facing * i
            if (this@tripwireHook[at].path().let { it == "tripwire" || it == "tripwire_hook" }) state.with("attached", true)?.let { writes += at to it }
        }
        return writes
    }

    private operator fun Directions.times(count: Int) = BlockPosition(x * count, y * count, z * count)

    private fun Level.default(name: String): BlockState? = registries.block[minecraft(name)]?.states?.default

    /** Waterlogging (statements 13 to 16). */
    private fun Level.water(state: BlockState, old: BlockState?, position: BlockPosition): BlockState = with(BlockSurvival) {
        if (state.value("waterlogged") == null) return state
        val path = state.path()
        val fluid = fluid(position)
        val water = when {
            path == "light" -> return state
            path.endsWith("_slab") && state.value("type") == "double" -> false
            old?.block == state.block -> return state
            path.endsWith("_coral") || path.endsWith("_coral_fan") || path.endsWith("_coral_wall_fan") || path == "conduit" -> fluidIn("water", fluid) && fluid.level == 8
            path == "small_dripleaf" -> fluidIn("water", fluid)
            else -> fluid.kind == FluidKind.WATER && fluid.source
        }
        return state.with("waterlogged", water) ?: state
    }

    private fun Level.waterSource(position: BlockPosition) = with(BlockSurvival) { fluid(position).let { it.kind == FluidKind.WATER && it.source } }

    internal fun Level.anyWater(position: BlockPosition) = with(BlockSurvival) { fluidIn("water", fluid(position)) }

    /** Statements 61 to 63: the standing (or ceiling) form or the wall proposal, by the first passing entry of L. */
    private fun standingOrWall(level: Level, context: Context, default: BlockState, wall: BlockState, attachment: Directions): BlockState? = with(BlockSurvival) {
        val position = context.position
        val standing = level.rule(context, default, default.path())
        val proposal = level.rule(context, wall, wall.path())
        for (direction in context.looking) {
            if (direction == attachment.inverted) continue
            val state = (if (direction == attachment) standing else if (direction.axis != Axes.Y) proposal else null) ?: continue
            if (!BlockSurvival.survives(level, position, state)) continue
            if (state === proposal && state.path().endsWith("_wall_hanging_sign") && !level.hangingAttach(position, state)) continue
            return state
        }
        return null
    }

    private fun Level.rule(context: Context, default: BlockState, path: String): BlockState? = with(BlockSurvival) {
        val level = this@rule
        val position = context.position
        val horizontal = context.horizontal
        val face = context.face
        val side = face.axis != Axes.Y
        val old = level[position]
        val below = level[position + Directions.DOWN]
        val above = level[position + Directions.UP]
        return when {
            path in FACING_PLAYER || path.endsWith("_glazed_terracotta") || path.endsWith("copper_golem_statue") || path.endsWith("_shelf") -> {
                var state = default.with("facing", horizontal.inverted) ?: return default
                if (path.endsWith("_shelf")) state = state.with("powered", signal(position)) ?: state
                if (path == "repeater") state = state.with("locked", locked(position, horizontal.inverted)) ?: state
                state
            }

            path == "decorated_pot" || path == "calibrated_sculk_sensor" -> default.with("facing", horizontal)
            path == "anvil" || path == "chipped_anvil" || path == "damaged_anvil" -> default.with("facing", clockwise(horizontal))
            path in RAILS -> default.with("shape", if (horizontal.axis == Axes.X) "east_west" else "north_south")
            path in FROM_LOOK -> default.with("facing", context.first.inverted)
            path == "observer" -> default.with("facing", context.first)
            path == "crafter" -> {
                val front = context.first.inverted
                val top = when (front) {
                    Directions.UP -> horizontal
                    Directions.DOWN -> horizontal.inverted
                    else -> Directions.UP
                }
                default.with("orientation", "${front.lowerName()}_${top.lowerName()}")?.with("triggered", signal(position))
            }

            path == "jigsaw" -> default.with("orientation", "${face.lowerName()}_${(if (side) Directions.UP else horizontal.inverted).lowerName()}")
            path == "shulker_box" || path.endsWith("_shulker_box") || path.endsWith("lightning_rod") || path in CLUSTERS -> default.with("facing", face)
            path == "end_rod" -> level[position + face.inverted].let { behind -> default.with("facing", if (behind.path() == "end_rod" && behind!!.facing() == face) face.inverted else face) }
            path == "hopper" -> default.with("facing", if (side) face.inverted else Directions.DOWN)?.with("enabled", true)
            path == "creaking_heart" -> creakingHeart(default, position, face.axis)
            listOf("x", "y", "z").all { default.with("axis", it) != null } -> default.with("axis", face.axis.name.lowercase())
            path.endsWith("_stairs") -> stairs(default, position, horizontal, face == Directions.DOWN || (side && context.high))
            path.endsWith("_slab") -> if (old?.block == default.block) old.with("type", "double")?.with("waterlogged", false) else default.with("type", if (face == Directions.DOWN || (side && context.high)) "top" else "bottom")
            path.endsWith("_trapdoor") -> {
                val state = if (!context.replacing && side) default.with("facing", face)?.with("half", if (context.high) "top" else "bottom") else default.with("facing", horizontal.inverted)?.with("half", if (face == Directions.UP) "bottom" else "top")
                if (signal(position)) state?.with("open", true)?.with("powered", true) else state
            }

            path in WALL_SEARCH || path == "redstone_wall_torch" || path.endsWith("_wall_sign") && !path.endsWith("_wall_hanging_sign") || path.endsWith("_wall_banner") || path.endsWith("_coral_wall_fan") -> {
                if (path == "ladder" && !context.replacing && level[context.clicked].let { it.path() == "ladder" && it!!.facing() == face }) return null
                val searched = if (path == "redstone_wall_torch") default("wall_torch") ?: return null else default
                val state = wallSearch(context, searched, false) ?: return null
                if (path == "redstone_wall_torch") default.with("facing", state.facing()) else state
            }

            path == "cocoa" -> wallSearch(context, default, true)
            path.endsWith("_wall_skull") || path.endsWith("_wall_head") -> context.looking.firstOrNull { it.axis != Axes.Y && !context.replaceable(level[position + it]) }?.let { default.with("facing", it.inverted)?.with("powered", signal(position)) }
            path.endsWith("_skull") || path.endsWith("_head") && path != "piston_head" -> default.with("rotation", segment(context.yaw))?.with("powered", signal(position))
            path.endsWith("_button") || path == "lever" || path == "grindstone" -> context.looking.firstNotNullOfOrNull { direction ->
                when (direction) {
                    Directions.UP -> default.with("face", "ceiling")?.with("facing", horizontal)
                    Directions.DOWN -> default.with("face", "floor")?.with("facing", horizontal)
                    else -> default.with("face", "wall")?.with("facing", direction.inverted)
                }?.takeIf { BlockSurvival.survives(level, position, it) }
            }

            path == "lantern" || path == "soul_lantern" || path.endsWith("copper_lantern") -> context.looking.firstNotNullOfOrNull { direction ->
                if (direction.axis != Axes.Y) null else default.with("hanging", direction == Directions.UP)?.takeIf { BlockSurvival.survives(level, position, it) }
            }

            path == "bell" -> bell(context, default)
            path == "vine" -> vine(context, if (old.path() == "vine") old!! else default, old.path() == "vine")
            path in MULTIFACE -> context.looking.firstOrNull { direction -> !(old?.block == default.block && old.value(direction.lowerName()) == "true") && attachable(position + direction, direction.inverted) }
                ?.let { direction -> (if (old?.block == default.block) old else default).with(direction.lowerName(), true) }

            path in SPELEOTHEMS -> speleothem(context, default)
            path.endsWith("_wall_hanging_sign") -> wallHangingSign(context, default)
            path.endsWith("_hanging_sign") -> ceilingHangingSign(context, default)
            path.endsWith("_sign") || path.endsWith("_banner") -> default.with("rotation", segment(context.yaw + 180.0f))
            path.endsWith("_fence_gate") -> {
                val walls = if (horizontal.axis == Axes.Z) arrayOf(Directions.WEST, Directions.EAST) else arrayOf(Directions.NORTH, Directions.SOUTH)
                val powered = signal(position)
                default.with("facing", horizontal)?.with("open", powered)?.with("powered", powered)?.with("in_wall", walls.any { has("walls", level[position + it]) })
            }

            path.endsWith("_fence") -> HORIZONTAL.fold(default) { state, n -> state.with(n.lowerName(), fenceConnects(default, level[position + n], position + n, n)) ?: state }
            bars(path) -> HORIZONTAL.fold(default) { state, n -> state.with(n.lowerName(), barsConnect(level[position + n], position + n, n)) ?: state }
            path.endsWith("_wall") -> wall(default, above, position + Directions.UP) { n -> wallConnects(level[position + n], position + n, n) }
            path == "campfire" || path == "soul_campfire" -> waterSource(position).let { water -> default.with("facing", horizontal)?.with("lit", !water)?.with("signal_fire", below.path() == "hay_block") }
            path == "redstone_wire" -> default.with("power", 0)?.let { wire(it, position) }
            path == "tripwire" -> HORIZONTAL.fold(default) { state, n ->
                val neighbour = level[position + n]
                state.with(n.lowerName(), neighbour.path() == "tripwire" || neighbour.path() == "tripwire_hook" && neighbour!!.facing() == n.inverted) ?: state
            }

            path == "chorus_plant" -> HORIZONTAL.plus(Directions.UP).fold(default.with("down", below.path().let { it == "chorus_plant" || it == "chorus_flower" } || has("supports_chorus_plant", below)) ?: default) { state, n ->
                state.with(n.lowerName(), level[position + n].path().let { it == "chorus_plant" || it == "chorus_flower" }) ?: state
            }

            path in MUSHROOM_BLOCKS -> Directions.VALUES.fold(default) { state, n -> state.with(n.lowerName(), level[position + n]?.block != default.block) ?: state }
            path == "pale_moss_carpet" -> HORIZONTAL.fold(default.with("bottom", true) ?: default) { state, n ->
                val value = when {
                    !attachable(position + n, n.inverted) -> "none"
                    above.path() == "pale_moss_carpet" && above.value(n.lowerName()) != "none" && above.value("bottom") == "false" -> "tall"
                    else -> "low"
                }
                state.with(n.lowerName(), value) ?: state
            }

            path.endsWith("_leaves") -> default.with("persistent", true)?.with("distance", Directions.VALUES.minOf { n ->
                val neighbour = level[position + n]
                when {
                    has("prevents_nearby_leaf_decay", neighbour) -> 0
                    neighbour.path().endsWith("_leaves") -> neighbour.value("distance")?.toIntOrNull() ?: 7
                    else -> 7
                } + 1
            }.coerceAtMost(7))

            path == "scaffolding" -> BlockSurvival.scaffoldingDistance(level, position).let { distance -> default.with("distance", distance)?.with("bottom", distance > 0 && below.path() != "scaffolding") }
            path in SNOWY -> default.with("snowy", has("snow", above))
            path == "note_block" -> default.with("instrument", instrument(position))
            path == "jukebox" -> default.with("playlist_mode", playlist(position))
            path == "redstone_lamp" -> default.with("lit", signal(position))
            path == "farmland" || path == "dirt_path" -> {
                if (path == "dirt_path") lift(position)
                if (BlockSurvival.survives(level, position, default)) default else default("dirt")
            }

            path.endsWith("_concrete_powder") -> {
                if (anyWater(position) || touchesWater(position)) default(path.removeSuffix("_powder")) else default
            }

            path == "potent_sulfur" -> default.with("potent_sulfur_state", sulfur(position))
            path.endsWith("_door") -> door(context, default)
            path in DOUBLE_PLANTS || path == "small_dripleaf" -> {
                if (position.y >= maxY || !context.replaceable(above)) return null
                if (path == "small_dripleaf") default.with("facing", horizontal.inverted) else default
            }

            path.endsWith("_bed") -> {
                val head = position + horizontal
                if (!context.replaceable(level[head]) || !insideBorder(head)) return null
                default.with("facing", horizontal)?.with("part", "foot")
            }

            path == "chest" || path == "trapped_chest" || path.endsWith("copper_chest") -> chest(context, default)
            old?.block == default.block && stacked(old, path) != null -> stacked(old, path)
            path == "pink_petals" || path == "wildflowers" || path == "leaf_litter" -> default.with("facing", horizontal.inverted)
            path == "seagrass" -> if (fullWater(position)) default else null
            path == "bamboo" -> bamboo(default, position, below, above)
            path in GROWING -> {
                if (path == "kelp" && !fullWater(position)) return null
                val next = level[position + GROWING[path]!!].path()
                if (next == path || next == "${path}_plant") default("${path}_plant") else default.with("age", random(25))
            }

            path in CORAL_BLOCKS -> {
                if (Directions.VALUES.none { anyWater(position + it) }) random(40)
                default
            }

            path == "mangrove_propagule" -> default.with("age", 4)?.with("hanging", false)
            path == "big_dripleaf" -> default.with("facing", if (below.path() == "big_dripleaf" || below.path() == "big_dripleaf_stem") below!!.facing() else horizontal.inverted)
            path == "test_block" -> testMode(context.stack)?.let { default.with("mode", it) } ?: default
            else -> default
        }
    }

    internal fun bars(path: String) = path == "iron_bars" || path.endsWith("copper_bars") || path == "glass_pane" || path.endsWith("_stained_glass_pane")

    private fun stacked(old: BlockState, path: String): BlockState? = with(BlockSurvival) {
        fun increment(name: String, limit: Int) = old.value(name)?.toIntOrNull()?.let { old.with(name, min(it + 1, limit)) }
        when {
            path == "snow" -> increment("layers", 8)
            path == "sea_pickle" -> increment("pickles", 4)
            path == "turtle_egg" -> increment("eggs", 4)
            path == "pink_petals" || path == "wildflowers" -> increment("flower_amount", 4)
            path == "leaf_litter" -> increment("segment_amount", 4)
            path == "candle" || path.endsWith("_candle") -> old.value("candles")?.toIntOrNull()?.let { old.with("candles", if (it >= 4) 1 else it + 1) }
            else -> null
        }
    }

    private fun Level.fullWater(position: BlockPosition) = with(BlockSurvival) { fluid(position).let { fluidIn("water", it) && it.level == 8 } }

    @Suppress("UNCHECKED_CAST")
    private fun testMode(stack: ItemStack?): String? {
        val entries = InteractionComponents[stack, InteractionComponents.BLOCK_STATE] as? List<Map<String, Any?>> ?: return null
        return entries.firstOrNull { it["name"] == "mode" }?.get("value")?.toString()
    }

    private fun Level.locked(position: BlockPosition, facing: Directions): Boolean = with(BlockSurvival) {
        return arrayOf(clockwise(facing), counterClockwise(facing)).any { direction ->
            val at = position + direction
            val side = this@locked[at]
            val path = side.path()
            (path == "repeater" || path == "comparator") && side!!.facing() == direction && side.value("powered") == "true" && (if (path == "repeater") 15 else comparatorOutput(at)) > 0
        }
    }

    private fun Level.creakingHeart(default: BlockState, position: BlockPosition, axis: Axes): BlockState? = with(BlockSurvival) {
        val name = axis.name.lowercase()
        val ends = Directions.VALUES.filter { it.axis == axis }.map { this@creakingHeart[position + it] }
        val state = when {
            ends.all { has("pale_oak_logs", it) && it.value("axis") == name } -> if (creakingActive(position)) "awake" else "dormant"
            else -> "uprooted"
        }
        return default.with("axis", name)?.with("natural", false)?.with("creaking_heart_state", state)
    }

    /** The stairs [default] with [facing], the half and the `shape` of statement 26. */
    internal fun Level.stairs(default: BlockState, position: BlockPosition, facing: Directions, top: Boolean): BlockState? = with(BlockSurvival) {
        val half = if (top) "top" else "bottom"
        val state = default.with("facing", facing)?.with("half", half) ?: return null
        fun stairs(state: BlockState?) = state.path().endsWith("_stairs") && state.value("half") == half
        fun same(at: BlockPosition) = this@stairs[at].let { stairs(it) && it!!.facing() == facing }
        val behind = this@stairs[position + facing]
        if (stairs(behind) && behind!!.facing().axis != facing.axis && !same(position + behind.facing().inverted)) {
            return state.with("shape", if (behind.facing() == counterClockwise(facing)) "outer_left" else "outer_right")
        }
        val front = this@stairs[position + facing.inverted]
        if (stairs(front) && front!!.facing().axis != facing.axis && !same(position + front.facing())) {
            return state.with("shape", if (front.facing() == counterClockwise(facing)) "inner_left" else "inner_right")
        }
        return state.with("shape", "straight")
    }

    private fun Level.wallSearch(context: Context, default: BlockState, toward: Boolean): BlockState? {
        for (direction in context.looking) {
            if (direction.axis == Axes.Y) continue
            val state = default.with("facing", if (toward) direction else direction.inverted) ?: continue
            if (BlockSurvival.survives(this, context.position, state)) return state
        }
        return null
    }

    private fun Level.bell(context: Context, default: BlockState): BlockState? = with(BlockSurvival) {
        val position = context.position
        val face = context.face
        fun survive(state: BlockState?) = state?.takeIf { BlockSurvival.survives(this@bell, position, it) }
        if (face.axis == Axes.Y) return survive(default.with("attachment", if (face == Directions.DOWN) "ceiling" else "floor")?.with("facing", context.horizontal))
        val facing = face.inverted
        val ends = Directions.VALUES.filter { it.axis == face.axis }
        val double = ends.all { sturdy(position + it, it.inverted) }
        val state = default.with("facing", facing) ?: return null
        survive(state.with("attachment", if (double) "double_wall" else "single_wall"))?.let { return it }
        return survive(state.with("attachment", if (sturdy(position + Directions.DOWN, Directions.UP)) "floor" else "ceiling"))
    }

    private fun Level.vine(context: Context, start: BlockState, replacing: Boolean): BlockState? = with(BlockSurvival) {
        val position = context.position
        val above = this@vine[position + Directions.UP]
        for (direction in context.looking) {
            if (direction == Directions.DOWN) continue
            val name = direction.lowerName()
            if (start.value(name) == "true") continue
            val supported = attachable(position + direction, direction.inverted) || (direction != Directions.UP && above.path() == "vine" && above.value(name) == "true")
            if (supported) return start.with(name, true)
        }
        return if (replacing) start else null
    }

    private fun Level.speleothem(context: Context, default: BlockState): BlockState? = with(BlockSurvival) {
        val level = this@speleothem
        val position = context.position
        fun valid(tip: Directions) = sturdy(position + tip.inverted, tip) || level[position + tip.inverted].let { it?.block == default.block && pointing(it, tip) }
        val tip = context.vertical.let { if (valid(it.inverted)) it.inverted else if (valid(it)) it else return null }
        var state = default.with("vertical_direction", tip.lowerName())?.with("thickness", thickness(default, position, tip, !context.sneaking)) ?: return null
        if (default.path() == "icicle") state = state.with("attached", pointing(state, tip) && level[position + tip.inverted].path() != "icicle") ?: state
        return state
    }

    private fun Level.pointing(state: BlockState?, direction: Directions) = with(BlockSurvival) { state.path() in SPELEOTHEMS && has("speleothems", state) && state.value("vertical_direction") == direction.lowerName() }

    /** The `thickness` of the speleothem [speleothem] with tip [tip] at [position] (statement 38.3). */
    internal fun Level.thickness(speleothem: BlockState, position: BlockPosition, tip: Directions, merge: Boolean): String = with(BlockSurvival) {
        val front = this@thickness[position + tip]
        return when {
            front?.block == speleothem.block && pointing(front, tip.inverted) -> if (merge || front.value("thickness") == "tip_merge") "tip_merge" else "tip"
            !pointing(front, tip) -> "tip"
            front.value("thickness") == "tip" || front.value("thickness") == "tip_merge" -> "frustum"
            pointing(this@thickness[position + tip.inverted], tip) -> "middle"
            else -> "base"
        }
    }

    private fun Level.ceilingHangingSign(context: Context, default: BlockState): BlockState? = with(BlockSurvival) {
        val above = this@ceilingHangingSign[context.position + Directions.UP]
        val horizontal = context.horizontal
        var hanging = !face(collision(context.position + Directions.UP), Directions.DOWN).isFull || context.sneaking
        if (has("all_hanging_signs", above) && !context.sneaking) {
            val facing = above!!.properties.entries.firstOrNull { it.key.name == "facing" }?.value as? Directions
            val rotation = above.value("rotation")?.toIntOrNull()
            if (facing != null && facing.axis != Axes.Y) {
                if (facing.axis == horizontal.axis) hanging = false
            } else if (rotation != null && (rotation in setOf(0, 8) && horizontal.axis == Axes.Z || rotation in setOf(4, 12) && horizontal.axis == Axes.X)) hanging = false
        }
        return default.with("attached", hanging)?.with("rotation", if (hanging) segment(context.yaw + 180.0f) else segment(horizontal.inverted))
    }

    private fun Level.wallHangingSign(context: Context, default: BlockState): BlockState? = with(BlockSurvival) {
        for (direction in context.looking) {
            if (direction.axis == Axes.Y || direction.axis == context.face.axis) continue
            val state = default.with("facing", direction.inverted) ?: continue
            if (hangingAttach(context.position, state)) return state
        }
        return null
    }

    private fun Level.exception(state: BlockState?) = with(BlockSurvival) {
        val path = state.path()
        path.endsWith("_leaves") || path in setOf("barrier", "carved_pumpkin", "jack_o_lantern", "melon", "pumpkin") || has("shulker_boxes", state)
    }

    private fun across(state: BlockState?, side: Directions): Boolean = with(BlockSurvival) {
        return state.path().endsWith("_fence_gate") && state!!.facing().axis != side.axis
    }

    private fun Level.solid(neighbour: BlockState?, at: BlockPosition, side: Directions) = with(BlockSurvival) { !exception(neighbour) && sturdy(neighbour, at, side.inverted) }

    /** The connection tests of statement 43 for the neighbour state [neighbour] at [at], on side [side] of the block. */
    internal fun Level.fenceConnects(fence: BlockState, neighbour: BlockState?, at: BlockPosition, side: Directions) = with(BlockSurvival) {
        solid(neighbour, at, side) || has("fences", neighbour) && has("wooden_fences", neighbour) == has("wooden_fences", fence) || across(neighbour, side)
    }

    internal fun Level.barsConnect(neighbour: BlockState?, at: BlockPosition, side: Directions) = with(BlockSurvival) { solid(neighbour, at, side) || bars(neighbour.path()) || has("walls", neighbour) }

    internal fun Level.wallConnects(neighbour: BlockState?, at: BlockPosition, side: Directions) = with(BlockSurvival) {
        has("walls", neighbour) || solid(neighbour, at, side) || bars(neighbour.path()) || across(neighbour, side)
    }

    private val STRIPS = mapOf(
        Directions.NORTH to doubleArrayOf(7.0, 0.0, 9.0, 9.0), Directions.EAST to doubleArrayOf(7.0, 7.0, 16.0, 9.0),
        Directions.SOUTH to doubleArrayOf(7.0, 7.0, 9.0, 16.0), Directions.WEST to doubleArrayOf(0.0, 7.0, 9.0, 9.0),
    )

    /** The wall [wall] with its sides and `up` from the connections and the block [above] at [top] (statement 43.3). */
    internal fun Level.wall(wall: BlockState, above: BlockState?, top: BlockPosition, connected: (Directions) -> Boolean): BlockState? = with(BlockSurvival) {
        val shape = above?.let { state -> BlockShapes[state.block.identifier]?.let { if (has("wall_side_shape_override", state)) it.outline(state.shapeProperties(), top) else it.collision(state.shapeProperties(), top) } }
        val section = face(shape, Directions.DOWN)
        fun covers(region: DoubleArray) = section.covers(region[0] / 16.0, region[1] / 16.0, region[2] / 16.0, region[3] / 16.0)
        val sides = HORIZONTAL.associateWith { n -> if (!connected(n)) "none" else if (covers(STRIPS[n]!!)) "tall" else "low" }
        fun none(n: Directions) = sides[n] == "none"
        fun tall(n: Directions) = sides[n] == "tall"
        val up = when {
            above.path().endsWith("_wall") && above.value("up") == "true" -> true
            HORIZONTAL.all { none(it) } || none(Directions.NORTH) != none(Directions.SOUTH) || none(Directions.EAST) != none(Directions.WEST) -> true
            tall(Directions.NORTH) && tall(Directions.SOUTH) || tall(Directions.EAST) && tall(Directions.WEST) -> false
            else -> has("wall_post_override", above) || covers(doubleArrayOf(7.0, 7.0, 9.0, 9.0))
        }
        return sides.entries.fold(wall.with("up", up) ?: return null) { state, (n, value) -> state.with(n.lowerName(), value) ?: state }
    }

    /** The connection value of side [n] of a wire at [position] (statements 45.1 to 45.3). */
    internal fun Level.wireSide(position: BlockPosition, n: Directions): String = with(BlockSurvival) {
        val level = this@wireSide
        val at = position + n
        val neighbour = level[at]
        val open = level[position + Directions.UP]?.stateFlags?.conductor != true
        val supports = neighbour.path().endsWith("_trapdoor") || sturdy(at, Directions.UP) || neighbour.path() == "hopper"
        return when {
            open && supports && level[at + Directions.UP].path() == "redstone_wire" -> if (sturdy(at, n.inverted)) "up" else "side"
            accepts(neighbour, n) || (neighbour?.stateFlags?.conductor != true && level[at + Directions.DOWN].path() == "redstone_wire") -> "side"
            else -> "none"
        }
    }

    /** The wire [wire] with all four sides recomputed and, when [fill], the fill rule applied (statement 45.4). */
    internal fun Level.wire(wire: BlockState, position: BlockPosition, fill: Boolean = true): BlockState = with(BlockSurvival) {
        val sides = HORIZONTAL.associateWith { wireSide(position, it) }.toMutableMap()
        fun connected(n: Directions) = sides[n] != "none"
        val northSouth = connected(Directions.NORTH) || connected(Directions.SOUTH)
        val eastWest = connected(Directions.EAST) || connected(Directions.WEST)
        if (fill && !northSouth) for (n in arrayOf(Directions.WEST, Directions.EAST)) if (!connected(n)) sides[n] = "side"
        if (fill && !eastWest) for (n in arrayOf(Directions.NORTH, Directions.SOUTH)) if (sides[n] == "none") sides[n] = "side"
        return sides.entries.fold(wire) { state, (n, value) -> state.with(n.lowerName(), value) ?: state }
    }

    private fun accepts(state: BlockState?, from: Directions): Boolean = with(BlockSurvival) {
        val path = state.path()
        return when (path) {
            "redstone_wire" -> true
            "repeater" -> state!!.facing().axis == from.axis
            "observer" -> state!!.facing() == from
            else -> source(path)
        }
    }

    private fun source(path: String) = path in SOURCES || path.endsWith("_pressure_plate") || path.endsWith("_button") || path.endsWith("lightning_rod")

    private fun head(state: BlockState?): String? = with(BlockSurvival) {
        val path = state.path()
        HEAD_INSTRUMENTS.entries.firstOrNull { (head, _) -> path == "${head}_head" || path == "${head}_skull" || path == "${head}_wall_head" || path == "${head}_wall_skull" }?.value
    }

    /** The `instrument` of a note block at [position] (statement 46.8); the instrument of the block below is in no spec (Open questions), so it is harp. */
    internal fun Level.instrument(position: BlockPosition): String = head(this[position + Directions.UP]) ?: "harp"

    /** The `playlist_mode` of a jukebox at [position] (statement 46.9). */
    internal fun Level.playlist(position: BlockPosition): Boolean = with(BlockSurvival) {
        val above = this@playlist[position + Directions.UP]
        has("jukebox_containers", above) && hasContainer(position + Directions.UP) && (above.value("type") == null || above.value("type") == "single")
    }

    /** Whether a neighbour above or beside [position] holds water and is not sturdy toward it, with the sturdiness evaluated at [position] (statement 48.3). */
    internal fun Level.touchesWater(position: BlockPosition): Boolean = with(BlockSurvival) {
        arrayOf(Directions.UP, Directions.NORTH, Directions.SOUTH, Directions.WEST, Directions.EAST).any { n -> anyWater(position + n) && !sturdy(this@touchesWater[position + n], position, n.inverted) }
    }

    /** The `potent_sulfur_state` of statement 48.4. */
    internal fun Level.sulfur(position: BlockPosition): String = with(BlockSurvival) {
        if (!waterSource(position + Directions.UP)) return "dry"
        val below = this@sulfur[position + Directions.DOWN]
        val fluid = fluid(position + Directions.DOWN)
        val still = fluid.empty || fluid.source
        return when {
            has("causes_continuous_geyser_eruptions", below) && still -> "continuous"
            has("causes_periodic_geyser_eruptions", below) && still -> "dormant"
            else -> "wet"
        }
    }

    private fun Level.door(context: Context, default: BlockState): BlockState? = with(BlockSurvival) {
        val level = this@door
        val position = context.position
        val above = position + Directions.UP
        if (position.y >= maxY || !context.replaceable(level[above])) return null
        val facing = context.horizontal
        val left = position + counterClockwise(facing)
        val right = position + clockwise(facing)
        fun full(at: BlockPosition) = if (level[at]?.stateFlags?.full == true) 1 else 0
        val balance = full(right) + full(right + Directions.UP) - full(left) - full(left + Directions.UP)
        fun door(at: BlockPosition) = level[at].let { it.path().endsWith("_door") && it.value("half") == "lower" }
        val doorLeft = door(left)
        val doorRight = door(right)
        val x = context.hit.x - position.x
        val z = context.hit.z - position.z
        val hinge = when {
            doorLeft && !doorRight || balance > 0 -> "right"
            doorRight && !doorLeft || balance < 0 -> "left"
            facing == Directions.WEST && z < 0.5 || facing == Directions.EAST && z > 0.5 || facing == Directions.NORTH && x > 0.5 || facing == Directions.SOUTH && x < 0.5 -> "right"
            else -> "left"
        }
        val powered = signal(position) || signal(above)
        return default.with("facing", facing)?.with("half", "lower")?.with("hinge", hinge)?.with("powered", powered)?.with("open", powered)
    }

    private fun Level.chest(context: Context, default: BlockState): BlockState? = with(BlockSurvival) {
        val level = this@chest
        val position = context.position
        val copper = default.path().endsWith("copper_chest")
        fun candidate(side: Directions): Directions? {
            val state = level[position + side] ?: return null
            val pairs = if (copper) has("copper_chests", state) else state.block == default.block
            return if (pairs && state.value("type") == "single") state.facing() else null
        }

        var facing = context.horizontal.inverted
        val face = context.face
        var type = "single"
        if (context.sneaking) {
            if (face.axis != Axes.Y) candidate(face.inverted)?.takeIf { it.axis != face.axis }?.let {
                facing = it
                type = if (counterClockwise(it) == face.inverted) "right" else "left"
            }
        } else if (candidate(clockwise(facing)) == facing) {
            type = "left"
        } else if (candidate(counterClockwise(facing)) == facing) {
            type = "right"
        }
        var block = default
        if (copper && type != "single") {
            val partner = level[position + if (type == "left") clockwise(facing) else counterClockwise(facing)]
            if (partner.path().endsWith("copper_chest")) {
                val waxed = default.path().startsWith("waxed_")
                val unwax = waxed != partner.path().startsWith("waxed_")
                fun considered(path: String) = if (unwax) path.removePrefix("waxed_") else path
                fun stage(path: String) = COPPER_STAGES.indexOfLast { it.isNotEmpty() && path.removePrefix("waxed_").startsWith(it) }.coerceAtLeast(0)
                val own = considered(default.path())
                val other = considered(partner.path())
                block = level.default(if (stage(own) <= stage(other)) own else other) ?: default
            }
        }
        return block.with("facing", facing)?.with("type", type)
    }

    private fun Level.bamboo(default: BlockState, position: BlockPosition, below: BlockState?, above: BlockState?): BlockState? = with(BlockSurvival) {
        if (!fluid(position).empty || !has("supports_bamboo", below)) return null
        return when {
            below.path() == "bamboo_sapling" -> default.with("age", 0)
            below.path() == "bamboo" -> default.with("age", if ((below.value("age")?.toIntOrNull() ?: 0) > 0) 1 else 0)
            above.path() == "bamboo" -> default.with("age", above.value("age") ?: "0")
            else -> default("bamboo_sapling")
        }
    }

    /** Neighbour signal at [position] (statement 10). */
    fun Level.signal(position: BlockPosition): Boolean = SIGNAL_ORDER.any { direction -> power(position + direction, direction.inverted) > 0 }

    private fun Level.power(position: BlockPosition, toward: Directions): Int {
        val state = this[position]
        val own = output(state, position, toward, false)
        if (state?.stateFlags?.conductor != true) return own
        return max(own, Directions.VALUES.maxOf { direction -> output(this[position + direction], position + direction, direction.inverted, true) })
    }

    /** The signal [state] at [position] sends toward [toward], or its direct signal when [direct]; outputs per block are outside the spec (Open questions). */
    private fun Level.output(state: BlockState?, position: BlockPosition, toward: Directions, direct: Boolean): Int = with(BlockSurvival) {
        val path = state.path()
        val powered = state.value("powered") == "true"
        val power = state.value("power")?.toIntOrNull()
        return when {
            path == "redstone_block" -> if (direct) 0 else 15
            path == "redstone_torch" -> if (state.value("lit") != "true") 0 else if (direct) (if (toward == Directions.UP) 15 else 0) else if (toward != Directions.DOWN) 15 else 0
            path == "redstone_wall_torch" -> if (state.value("lit") != "true") 0 else if (direct) (if (toward == Directions.UP) 15 else 0) else if (toward != state!!.facing().inverted) 15 else 0
            path == "lever" || path.endsWith("_button") -> if (!powered) 0 else if (!direct) 15 else if (toward == attached(state!!)) 15 else 0
            path.endsWith("_pressure_plate") -> (power ?: if (powered) 15 else 0).let { if (!direct || toward == Directions.DOWN) it else 0 }
            path == "repeater" || path == "observer" -> if (powered && toward == state!!.facing().inverted) 15 else 0
            path == "comparator" -> if (powered && toward == state!!.facing().inverted) comparatorOutput(position) else 0
            path == "redstone_wire" -> when {
                power == null || power == 0 || toward == Directions.UP -> 0
                toward == Directions.DOWN -> power
                else -> if (state.value(toward.lowerName()) != "none") power else 0
            }

            path == "detector_rail" || path == "lectern" -> if (powered && (!direct || toward == Directions.DOWN)) 15 else 0
            path == "tripwire_hook" || path.endsWith("lightning_rod") -> if (powered && (!direct || toward == state!!.facing().inverted)) 15 else 0
            path == "daylight_detector" || path == "target" -> if (direct) 0 else power ?: 0
            path == "sculk_sensor" || path == "calibrated_sculk_sensor" -> (power ?: 0).let { if (!direct || toward == Directions.DOWN) it else 0 }
            else -> 0
        }
    }

    private fun attached(state: BlockState): Directions = with(BlockSurvival) {
        when (state.value("face")) {
            "floor" -> Directions.DOWN
            "ceiling" -> Directions.UP
            else -> state.facing().inverted
        }
    }

    private val SCAFFOLDING = minecraft("scaffolding")
}
