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
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.decoration.Marker
import org.libreblock.data.entities.entities.decoration.armorstand.ArmorStand
import org.libreblock.data.entities.entities.display.TextDisplayEntity
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.blocks.BlockStateTestUtil.state
import org.libreblock.data.registries.blocks.shapes.ShapeContext
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.manager.PropertyStateManager
import org.libreblock.data.registries.blocks.updates.ShapeUpdates
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPositionUtil.center
import org.libreblock.input.interaction.InteractionMath
import org.libreblock.input.interaction.InteractionSpecUtil
import org.libreblock.input.interaction.InteractionSpecUtil.entity
import org.libreblock.input.interaction.InteractionSpecUtil.spawn
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.annotations.Test

/** block/placement-state test vectors. */
@Test(groups = ["block"])
class BlockPlacementTest {
    private val registries: Registries get() = CreativeTestUtil.vanilla

    private class Level(override val registries: Registries, override val tags: TagManager?) : BlockPlacement.Level {
        val blocks = HashMap<BlockPosition, BlockState>()
        val containers = HashSet<BlockPosition>()
        val draws = ArrayList<Int>()
        val lifts = ArrayList<BlockPosition>()
        val lids = HashMap<BlockPosition, Double>()
        var creaking = false
        override val maxY get() = 319
        override fun get(position: BlockPosition) = blocks[position]
        override fun rawLight(position: BlockPosition) = 15
        override fun hasContainer(position: BlockPosition) = position in containers
        override fun creakingActive(position: BlockPosition) = creaking
        override fun shapeContext(position: BlockPosition) = ShapeContext(lid = lids[position] ?: 0.0)
        override fun lift(position: BlockPosition) {
            lifts += position
        }

        override fun random(bound: Int): Int {
            draws += bound
            return 13 % bound
        }
    }

    private fun s(name: String, vararg properties: Pair<String, String>) = registries.state(name, *properties)

    private fun BlockState.value(name: String): String? {
        val (property, value) = properties.entries.firstOrNull { it.key.name == name } ?: return null
        return (block.states as PropertyStateManager).name(property, value)
    }

    private fun level(vararg blocks: Pair<BlockPosition, BlockState>, tags: TagManager? = vanilla) = Level(registries, tags).also { it.blocks += blocks }

    private class Click(val clicked: BlockPosition, val face: Directions, val hit: Vec3d)

    /** "Top of X": F up on the block below P; "side n": F = n on the block at P − n; [h]: hit height over the clicked block. */
    private fun top(at: BlockPosition = B) = click(at, Directions.UP)
    private fun bottom(at: BlockPosition = A) = click(at, Directions.DOWN)
    private fun side(face: Directions, h: Double = 0.5) = click(P - face, face, h)
    private fun click(at: BlockPosition, face: Directions, h: Double? = null): Click {
        val hit = at.center + Vec3d(face.vectord.x * 0.5, face.vectord.y * 0.5, face.vectord.z * 0.5)
        return Click(at, face, if (h == null) hit else Vec3d(hit.x, at.y + h, hit.z))
    }

    private fun context(level: Level, block: String, click: Click, yaw: Float = 0.0f, pitch: Float = 0.0f, sneaking: Boolean = false, operator: Boolean = false, stack: ItemStack? = null, hit: Vec3d = click.hit): BlockPlacement.Context {
        level.blocks.putIfAbsent(click.clicked, s("stone"))
        return BlockPlacement.context(level, click.clicked, click.face, hit, false, registries.block[minecraft(block)]!!, stack, yaw, pitch, sneaking, operator)
    }

    /** The placement state of statements 11 to 65 without survival, or null. */
    private fun propose(level: Level, block: String, click: Click = top(), yaw: Float = 0.0f, pitch: Float = 0.0f, sneaking: Boolean = false, operator: Boolean = false, stack: ItemStack? = null, hit: Vec3d = click.hit): BlockState? {
        var context = context(level, block, click, yaw, pitch, sneaking, operator, stack, hit)
        if (!BlockPlacement.canPlace(level, context)) return null
        if (block == "scaffolding") context = BlockPlacement.scaffold(level, context) ?: return null
        return BlockPlacement.state(level, context, s(block))
    }

    /** The surviving placement state, or null when the placement fails on the client. */
    private fun place(level: Level, block: String, click: Click = top(), yaw: Float = 0.0f, pitch: Float = 0.0f, sneaking: Boolean = false, operator: Boolean = false, stack: ItemStack? = null, hit: Vec3d = click.hit): BlockState? {
        val context = context(level, block, click, yaw, pitch, sneaking, operator, stack, hit).let { if (block == "scaffolding") BlockPlacement.scaffold(level, it) ?: return null else it }
        val state = propose(level, block, click, yaw, pitch, sneaking, operator, stack, hit) ?: return null
        return state.takeIf { BlockPlacement.survives(level, context, it) }
    }

    private fun assertValues(state: BlockState?, vararg values: Pair<String, String>) {
        for ((key, value) in values) assertEquals(state?.value(key), value, "$key of $state")
    }

    private val vanilla: TagManager by lazy {
        val woods = WOODS.filter { it != "crimson" && it != "warped" }
        val blocks = mapOf(
            "walls" to listOf("cobblestone_wall", "mossy_cobblestone_wall", "stone_brick_wall", "brick_wall"),
            "fences" to WOODS.map { "${it}_fence" } + "nether_brick_fence",
            "wooden_fences" to WOODS.map { "${it}_fence" },
            "shulker_boxes" to listOf("shulker_box") + COLORS.map { "${it}_shulker_box" },
            "wall_post_override" to listOf("torch", "soul_torch", "redstone_torch", "copper_torch", "tripwire") + WOODS.map { "${it}_sign" } + WOODS.map { "${it}_wall_sign" } +
                COLORS.map { "${it}_banner" } + COLORS.map { "${it}_wall_banner" } + listOf("stone_pressure_plate", "cactus_flower", "brown_mushroom", "red_mushroom"),
            "wall_side_shape_override" to listOf("honey_block"),
            "all_hanging_signs" to WOODS.map { "${it}_hanging_sign" } + WOODS.map { "${it}_wall_hanging_sign" },
            "wall_hanging_signs" to WOODS.map { "${it}_wall_hanging_sign" },
            "copper_chests" to COPPER.map { "${it}copper_chest" },
            "jukebox_containers" to listOf("chest", "trapped_chest") + COPPER.map { "${it}copper_chest" },
            "prevents_nearby_leaf_decay" to woods.map { "${it}_log" } + listOf("jungle_log", "pale_oak_log"),
            "pale_oak_logs" to listOf("pale_oak_log", "pale_oak_wood", "stripped_pale_oak_log", "stripped_pale_oak_wood"),
            "speleothems" to listOf("icicle", "pointed_dripstone", "sulfur_spike"),
            "snow" to listOf("snow", "snow_block", "powder_snow"),
            "supports_bamboo" to listOf("sand", "dirt", "grass_block", "gravel", "bamboo", "bamboo_sapling"),
            "supports_chorus_plant" to listOf("end_stone"),
            "supports_cocoa" to listOf("jungle_log"),
            "supports_vegetation" to listOf("dirt", "grass_block"),
            "supports_small_dripleaf" to listOf("clay", "moss_block"),
            "supports_big_dripleaf" to listOf("clay", "dirt"),
            "supports_mangrove_propagule" to listOf("dirt", "clay"),
            "causes_continuous_geyser_eruptions" to listOf("lava"),
            "causes_periodic_geyser_eruptions" to listOf("magma_block"),
        )
        TagManager(
            mapOf(
                MinecraftTagTypes.BLOCK to TagList(blocks.entries.associate { (tag, ids) -> minecraft(tag) to Tag(ids.mapNotNull { registries.block[minecraft(it)] }.toSet()) }),
                MinecraftTagTypes.FLUID to TagList(mapOf(minecraft("water") to Tag(setOf(registries.fluid[minecraft("water")]!!)))),
            ).unsafeCast(),
        )
    }

    private val stone get() = s("stone")
    private val waterSource get() = s("water")

    fun `context and terms`() {
        assertEquals(listOf(0.0f, 80.0f, 180.0f, -90.0f).map { InteractionMath.horizontal(it) }, listOf(Directions.SOUTH, Directions.WEST, Directions.NORTH, Directions.EAST))
        val level = level()
        fun looking(click: Click) = context(level, "stone", click).looking.toList()
        assertEquals(looking(top()), listOf(Directions.DOWN, Directions.SOUTH, Directions.WEST, Directions.EAST, Directions.UP, Directions.NORTH))
        assertEquals(looking(bottom()), listOf(Directions.UP, Directions.SOUTH, Directions.DOWN, Directions.WEST, Directions.EAST, Directions.NORTH))
        assertEquals(looking(side(Directions.SOUTH)), listOf(Directions.NORTH, Directions.SOUTH, Directions.DOWN, Directions.WEST, Directions.EAST, Directions.UP))
        assertEquals(looking(side(Directions.WEST)), listOf(Directions.EAST, Directions.SOUTH, Directions.DOWN, Directions.WEST, Directions.UP, Directions.NORTH))
        assertEquals(listOf(0.0f, 12.0f, -90.0f, 359.0f, 370.0f).map { BlockPlacement.segment(it + 180.0f) }, listOf(8, 9, 4, 8, 8))
        assertEquals(listOf(0.0f, 90.0f).map { BlockPlacement.segment(it) }, listOf(0, 4))
        assertEquals(BlockPlacement.segment(Float.MAX_VALUE), Int.MAX_VALUE and 0x0F)
    }

    fun `facing the player, D and L0`() {
        assertValues(place(level(), "furnace"), "facing" to "north")
        assertValues(place(level(), "anvil"), "facing" to "west")
        assertValues(place(level(), "campfire"), "facing" to "south")
        assertValues(place(level(), "barrel"), "facing" to "north")
        assertValues(place(level(), "barrel", pitch = 90.0f), "facing" to "up")
        assertValues(place(level(), "observer", pitch = 90.0f), "facing" to "down")
        assertValues(place(level(), "crafter"), "orientation" to "north_up")
        assertValues(place(level(), "crafter", pitch = 90.0f), "orientation" to "up_south")
        assertValues(place(level(), "jigsaw", operator = true), "orientation" to "up_north")
        assertValues(place(level(), "hopper", side(Directions.EAST)), "facing" to "west")
        assertValues(place(level(), "hopper"), "facing" to "down", "enabled" to "true")
        assertValues(place(level(B to s("end_rod", "facing" to "up")), "end_rod"), "facing" to "down")
        assertValues(place(level(), "end_rod"), "facing" to "up")
        assertValues(place(level(), "oak_log", side(Directions.EAST)), "axis" to "x")
        assertValues(place(level(), "oak_log"), "axis" to "y")
        assertValues(place(level(), "decorated_pot"), "facing" to "south", "cracked" to "false")
        assertValues(place(level(), "lectern"), "facing" to "north", "has_book" to "false")
    }

    fun rails() {
        for ((yaw, shape) in listOf(0.0f to "north_south", -90.0f to "east_west", 180.0f to "north_south")) assertValues(place(level(), "rail", yaw = yaw), "shape" to shape, "waterlogged" to "false")
        assertValues(place(level(P to waterSource), "rail"), "shape" to "north_south", "waterlogged" to "true")
        assertValues(place(level(E to s("redstone_block")), "powered_rail", yaw = 90.0f), "shape" to "east_west", "powered" to "false")
        assertValues(place(level(E to s("rail"), S to s("rail")), "rail"), "shape" to "north_south")
    }

    fun repeater() {
        assertValues(place(level(E to s("repeater", "facing" to "east", "powered" to "true")), "repeater"), "facing" to "north", "locked" to "true")
        assertValues(place(level(E to s("repeater", "facing" to "east", "powered" to "false")), "repeater"), "locked" to "false")
        assertValues(place(level(E to s("repeater", "facing" to "west", "powered" to "true")), "repeater"), "locked" to "false")
    }

    fun stairs() {
        assertValues(place(level(), "oak_stairs"), "facing" to "south", "half" to "bottom", "shape" to "straight")
        assertValues(place(level(), "oak_stairs", side(Directions.NORTH, 0.7)), "half" to "top")
        assertValues(place(level(), "oak_stairs", side(Directions.NORTH, 0.5)), "half" to "bottom")
        assertValues(place(level(S to s("oak_stairs", "facing" to "east")), "oak_stairs"), "shape" to "outer_left")
        assertValues(place(level(N to s("oak_stairs", "facing" to "east")), "oak_stairs"), "shape" to "inner_left")
    }

    fun slabs() {
        assertValues(place(level(), "stone_slab", side(Directions.NORTH, 0.5)), "type" to "bottom")
        assertValues(place(level(), "stone_slab", side(Directions.NORTH, 0.5000001)), "type" to "top")
        assertValues(place(level(), "stone_slab", bottom()), "type" to "top")
        assertValues(place(level(P to s("stone_slab", "type" to "bottom", "waterlogged" to "true")), "stone_slab", click(P, Directions.UP)), "type" to "double", "waterlogged" to "false")
        assertValues(place(level(P to waterSource), "stone_slab"), "type" to "bottom", "waterlogged" to "true")
    }

    fun trapdoors() {
        assertValues(place(level(), "oak_trapdoor", side(Directions.NORTH, 0.25)), "facing" to "north", "half" to "bottom")
        assertValues(place(level(), "oak_trapdoor"), "facing" to "north", "half" to "bottom")
        assertValues(place(level(), "oak_trapdoor", bottom()), "half" to "top")
        assertValues(place(level(P to s("short_grass")), "oak_trapdoor", click(P, Directions.WEST, 0.2)), "facing" to "north", "half" to "top")
        assertValues(place(level(E to s("redstone_block")), "oak_trapdoor"), "open" to "true", "powered" to "true")
    }

    fun `wall searches`() {
        assertEquals(place(level(), "torch"), s("torch"))
        assertEquals(place(level(E to stone), "torch", side(Directions.WEST)), s("wall_torch", "facing" to "west"))
        assertEquals(place(level(P to s("short_grass"), S to stone, B to stone), "torch", click(P, Directions.UP)), s("wall_torch", "facing" to "north"))
        assertEquals(place(level(E to stone), "redstone_torch", side(Directions.WEST)), s("redstone_wall_torch", "facing" to "west"))
        assertEquals(place(level(), "oak_sign"), s("oak_sign", "rotation" to "8"))
        assertEquals(place(level(N to stone, P to waterSource), "oak_sign", side(Directions.SOUTH)), s("oak_wall_sign", "facing" to "south", "waterlogged" to "true"))
        assertEquals(place(level(N to stone), "zombie_head", side(Directions.SOUTH)), s("zombie_wall_head", "facing" to "south"))
        assertEquals(place(level(), "zombie_head", yaw = 90.0f), s("zombie_head", "rotation" to "4"))
        assertEquals(place(level(A to stone), "oak_hanging_sign", bottom()), s("oak_hanging_sign", "attached" to "false", "rotation" to "8"))
        assertEquals(place(level(A to s("oak_fence")), "oak_hanging_sign", bottom()), s("oak_hanging_sign", "attached" to "true", "rotation" to "8"))
        assertEquals(place(level(N to stone), "oak_hanging_sign", side(Directions.SOUTH)), s("oak_wall_hanging_sign", "facing" to "east"))
        assertValues(place(level(P to waterSource), "tube_coral_fan"), "waterlogged" to "true")
        assertValues(place(level(N to stone), "ladder", side(Directions.SOUTH)), "facing" to "south")
        assertNull(place(level(N to s("ladder", "facing" to "south")), "ladder", side(Directions.SOUTH)))
        assertValues(place(level(N to s("jungle_log")), "cocoa", side(Directions.SOUTH)), "facing" to "north")
        assertValues(place(level(N to stone), "tripwire_hook", side(Directions.SOUTH)), "facing" to "south", "attached" to "false", "powered" to "false")
    }

    fun `face attached, lanterns and bells`() {
        assertValues(place(level(), "stone_button"), "face" to "floor", "facing" to "south")
        assertValues(place(level(N to stone), "stone_button", side(Directions.SOUTH)), "face" to "wall", "facing" to "south")
        assertValues(place(level(A to stone), "stone_button", bottom()), "face" to "ceiling", "facing" to "south")
        assertValues(place(level(P to s("short_grass")), "grindstone", click(P, Directions.UP)), "face" to "wall", "facing" to "north")
        assertValues(place(level(A to stone), "lantern", bottom()), "hanging" to "true")
        assertValues(place(level(S to stone, B to stone), "lantern", side(Directions.NORTH)), "hanging" to "false")
        assertValues(place(level(W to stone), "bell", side(Directions.EAST)), "attachment" to "single_wall", "facing" to "west")
        assertValues(place(level(W to stone, E to stone), "bell", side(Directions.EAST)), "attachment" to "double_wall", "facing" to "west")
        assertValues(place(level(W to s("oak_fence"), B to stone), "bell", side(Directions.EAST)), "attachment" to "floor", "facing" to "west")
        assertValues(place(level(), "bell"), "attachment" to "floor", "facing" to "south")
    }

    fun `vines, multiface blocks and speleothems`() {
        assertEquals(place(level(N to stone), "vine", side(Directions.SOUTH)), s("vine", "north" to "true"))
        val slab = level(A to s("stone_slab", "type" to "bottom"))
        assertEquals(propose(slab, "vine", bottom()), s("vine", "up" to "true"))
        assertNull(place(slab, "vine", bottom()))
        assertEquals(place(level(P to s("vine", "north" to "true"), N to stone, S to stone), "vine", click(P, Directions.SOUTH)), s("vine", "north" to "true", "south" to "true"))
        assertEquals(place(level(P to waterSource), "glow_lichen"), s("glow_lichen", "down" to "true", "waterlogged" to "true"))
        assertValues(place(level(), "pointed_dripstone"), "vertical_direction" to "up", "thickness" to "tip")
        val tip = s("pointed_dripstone", "vertical_direction" to "down", "thickness" to "tip")
        assertValues(place(level(A to tip), "pointed_dripstone"), "thickness" to "tip_merge")
        assertValues(place(level(A to tip), "pointed_dripstone", sneaking = true), "thickness" to "tip")
        assertValues(place(level(A to stone, BlockPosition(0, 63, 0) to tip), "pointed_dripstone", side(Directions.NORTH), pitch = -30.0f), "vertical_direction" to "down", "thickness" to "frustum")
        val frustum = s("pointed_dripstone", "vertical_direction" to "down", "thickness" to "frustum")
        assertValues(place(level(A to stone, B to frustum), "pointed_dripstone", side(Directions.NORTH), pitch = -30.0f), "thickness" to "base")
        assertValues(place(level(A to s("pointed_dripstone", "vertical_direction" to "down"), B to frustum), "pointed_dripstone", side(Directions.NORTH), pitch = -30.0f), "thickness" to "middle")
        assertValues(place(level(A to stone), "pointed_dripstone", side(Directions.NORTH)), "vertical_direction" to "down")
        assertValues(place(level(A to stone), "icicle", side(Directions.NORTH)), "attached" to "true")
        assertValues(place(level(A to s("icicle", "vertical_direction" to "down")), "icicle", side(Directions.NORTH)), "attached" to "false")
    }

    fun connections() {
        assertValues(place(level(E to s("oak_fence"), W to s("nether_brick_fence"), N to s("glass"), S to s("melon")), "oak_fence"), "east" to "true", "west" to "false", "north" to "true", "south" to "false")
        assertValues(place(level(N to s("oak_fence_gate", "facing" to "east")), "oak_fence"), "north" to "true")
        assertValues(place(level(E to s("cobblestone_wall"), W to s("oak_fence")), "glass_pane"), "east" to "true", "west" to "false")
        assertValues(place(level(N to stone), "cobblestone_wall"), "north" to "low", "south" to "none", "up" to "true")
        assertValues(place(level(N to stone, S to stone), "cobblestone_wall"), "north" to "low", "south" to "low", "up" to "false")
        assertValues(place(level(N to stone, S to stone, A to s("torch")), "cobblestone_wall"), "up" to "true")
        assertValues(place(level(N to stone, S to stone, A to stone), "cobblestone_wall"), "north" to "tall", "south" to "tall", "up" to "false")
        assertValues(place(level(W to s("cobblestone_wall")), "oak_fence_gate"), "in_wall" to "true", "facing" to "south")
        assertValues(place(level(P to waterSource), "campfire"), "waterlogged" to "true", "lit" to "false")
        assertValues(place(level(B to s("hay_block")), "campfire", click(B, Directions.UP)), "signal_fire" to "true")
    }

    fun `redstone wire`() {
        assertEquals(place(level(), "redstone_wire"), s("redstone_wire", "north" to "side", "east" to "side", "south" to "side", "west" to "side", "power" to "0"))
        assertValues(place(level(E to s("redstone_wire")), "redstone_wire"), "east" to "side", "west" to "side", "north" to "none", "south" to "none")
        assertValues(place(level(E to stone, BlockPosition(1, 65, 0) to s("redstone_wire")), "redstone_wire"), "east" to "up", "west" to "side")
        assertValues(place(level(N to s("repeater", "facing" to "north")), "redstone_wire"), "north" to "side", "south" to "side")
    }

    fun `wire next to an opening shulker box`() {
        fun level(lid: Double) = level(N to s("redstone_wire"), E to s("shulker_box"), BlockPosition(1, 63, 0) to s("redstone_wire")).also { it.lids[E] = lid }
        assertValues(place(level(0.0), "redstone_wire"), "east" to "none", "north" to "side")
        assertValues(place(level(0.5), "redstone_wire"), "east" to "side", "north" to "side")
    }

    fun `wire sources and note block instrument (other corrections-1 section 4)`() {
        assertValues(place(level(E to s("lever", "powered" to "false")), "redstone_wire"), "east" to "side", "west" to "side", "north" to "none", "south" to "none")
        assertValues(place(level(E to s("test_block")), "redstone_wire"), "east" to "side", "west" to "side", "north" to "side", "south" to "side")
        assertValues(place(level(E to s("test_block"), N to s("redstone_wire")), "redstone_wire"), "east" to "none", "west" to "none", "north" to "side", "south" to "side")
        assertValues(place(level(E to s("jukebox")), "redstone_wire"), "east" to "side", "west" to "side", "north" to "none", "south" to "none")
        assertValues(place(level(B to s("gold_block"), A to s("air")), "note_block", side(Directions.NORTH)), "instrument" to "bell")
    }

    fun `feature check (other corrections-1 statement 13)`() {
        val block = registries.block[minecraft("stone")]!!
        assertEquals(BlockPlacement.featureEnabled(block, setOf(minecraft("vanilla"))), true)
        for (entry in listOf(block, registries.block[minecraft("crafter")]!!, registries.block[minecraft("oak_door")]!!)) assertEquals(BlockPlacement.featureEnabled(entry, setOf(minecraft("vanilla"), minecraft("minecart_improvements"))), true)
        assertEquals(BlockPlacement.featureEnabled(block, emptySet()), false)
        assertEquals(BlockPlacement.featureEnabled(block, setOf(minecraft("redstone_experiments"))), false)

        val player = modern()
        val world = player.session.world
        world[B] = stone
        player.session.features = emptySet()
        player.use(B, Directions.UP, "stone")
        assertNull(world[P])
        player.session.features = setOf(minecraft("vanilla"))
        player.use(B, Directions.UP, "stone")
        assertEquals(world[P], stone)
    }

    fun `neighbour derived states`() {
        assertValues(place(level(S to s("tripwire"), N to s("tripwire_hook", "facing" to "south")), "tripwire"), "south" to "true", "north" to "true")
        assertValues(place(level(B to s("end_stone"), A to s("chorus_flower")), "chorus_plant", side(Directions.NORTH)), "down" to "true", "up" to "true")
        assertValues(place(level(B to s("brown_mushroom_block")), "brown_mushroom_block"), "down" to "false", "up" to "true", "north" to "true", "east" to "true", "south" to "true", "west" to "true")
        assertValues(place(level(E to stone, A to s("pale_moss_carpet", "bottom" to "false", "east" to "low")), "pale_moss_carpet"), "bottom" to "true", "east" to "tall", "north" to "none", "south" to "none", "west" to "none")
        assertValues(place(level(N to s("oak_log")), "oak_leaves"), "distance" to "1", "persistent" to "true")
        assertValues(place(level(E to s("oak_leaves", "distance" to "3")), "oak_leaves"), "distance" to "4")
        assertValues(place(level(A to s("snow")), "grass_block"), "snowy" to "true")
        assertValues(place(level(A to s("zombie_head")), "note_block"), "instrument" to "zombie")
        assertValues(place(level(B to s("air")), "note_block", side(Directions.NORTH)), "instrument" to "harp")
        assertValues(place(level(), "note_block"), "instrument" to "basedrum")
        assertValues(place(level(B to s("oak_planks")), "note_block"), "instrument" to "bass")
        assertValues(place(level(B to s("skeleton_skull")), "note_block", side(Directions.NORTH)), "instrument" to "harp")
        assertValues(place(level(A to s("creeper_head"), B to s("dragon_head")), "note_block", side(Directions.NORTH)), "instrument" to "creeper")
        assertValues(place(level(A to s("zombie_wall_head")), "note_block"), "instrument" to "basedrum")
        val chest = level(A to s("chest"))
        chest.containers += A
        assertValues(place(chest, "jukebox"), "playlist_mode" to "true")
        assertValues(place(level(A to s("chest")), "jukebox"), "playlist_mode" to "false")
        assertValues(place(level(E to s("redstone_block")), "redstone_lamp"), "lit" to "true")
        val heart = level(W to s("pale_oak_log", "axis" to "x"), E to s("pale_oak_log", "axis" to "x"))
        assertValues(place(heart, "creaking_heart", side(Directions.EAST)), "axis" to "x", "creaking_heart_state" to "dormant", "natural" to "false")
        heart.creaking = true
        assertValues(place(heart, "creaking_heart", side(Directions.EAST)), "creaking_heart_state" to "awake")
        assertValues(place(level(), "creaking_heart", side(Directions.EAST)), "creaking_heart_state" to "uprooted")
    }

    fun `neighbour tested replacements`() {
        assertEquals(place(level(A to stone), "farmland"), s("dirt"))
        val path = level(A to stone)
        assertEquals(place(path, "dirt_path"), s("dirt"))
        assertEquals(path.lifts, listOf(P))
        val keptPath = level()
        assertEquals(place(keptPath, "dirt_path"), s("dirt_path"))
        assertEquals(keptPath.lifts, emptyList<BlockPosition>())
        assertEquals(place(level(), "farmland"), s("farmland"))
        assertEquals(place(level(E to waterSource), "white_concrete_powder"), s("white_concrete"))
        assertEquals(place(level(E to s("oak_slab", "waterlogged" to "true", "type" to "double")), "white_concrete_powder"), s("white_concrete_powder"))
        assertEquals(place(level(B to waterSource), "white_concrete_powder", side(Directions.NORTH)), s("white_concrete_powder"))
        assertEquals(place(level(P to s("seagrass"), B to stone), "white_concrete_powder", click(P, Directions.UP)), s("white_concrete"))
        assertValues(place(level(A to waterSource, B to s("magma_block")), "potent_sulfur", side(Directions.NORTH)), "potent_sulfur_state" to "dormant")
        assertValues(place(level(A to waterSource, B to s("lava")), "potent_sulfur", side(Directions.NORTH)), "potent_sulfur_state" to "continuous")
        assertValues(place(level(B to s("magma_block")), "potent_sulfur", side(Directions.NORTH)), "potent_sulfur_state" to "dry")
    }

    fun doors() {
        assertValues(place(level(), "oak_door", hit = Vec3d(0.3, 64.0, 0.5)), "hinge" to "right", "half" to "lower", "facing" to "south")
        assertValues(place(level(), "oak_door", hit = Vec3d(0.7, 64.0, 0.5)), "hinge" to "left")
        assertValues(place(level(E to stone, BlockPosition(1, 65, 0) to stone), "oak_door"), "hinge" to "left")
        assertValues(place(level(E to s("oak_door")), "oak_door"), "hinge" to "right")
        assertNull(place(level(A to stone), "oak_door"))
        assertNull(place(level(BlockPosition(0, 318, 0) to stone), "oak_door", top(BlockPosition(0, 318, 0))))
        assertValues(place(level(E to s("redstone_block")), "oak_door"), "powered" to "true", "open" to "true")
    }

    fun `double plants, beds and chests`() {
        assertEquals(place(level(B to s("grass_block")), "sunflower"), s("sunflower"))
        assertNull(place(level(B to s("grass_block"), A to stone), "sunflower"))
        assertEquals(place(level(B to s("clay"), P to waterSource, A to waterSource), "small_dripleaf"), s("small_dripleaf", "facing" to "north", "waterlogged" to "true"))
        assertEquals(propose(level(A to stone), "pitcher_crop"), s("pitcher_crop"))
        assertEquals(place(level(), "red_bed"), s("red_bed", "facing" to "south", "part" to "foot"))
        assertNull(place(level(S to stone), "red_bed"))
        assertValues(place(level(E to s("chest", "facing" to "north")), "chest"), "facing" to "north", "type" to "left")
        assertValues(place(level(E to s("chest", "facing" to "south")), "chest", side(Directions.WEST), sneaking = true), "facing" to "south", "type" to "right")
        assertValues(place(level(E to s("chest", "facing" to "east")), "chest", side(Directions.WEST), sneaking = true), "facing" to "north", "type" to "single")
        assertEquals(place(level(E to s("waxed_copper_chest", "facing" to "north")), "oxidized_copper_chest"), s("copper_chest", "facing" to "north", "type" to "left"))
        assertEquals(place(level(E to s("exposed_copper_chest", "facing" to "north")), "copper_chest"), s("copper_chest", "facing" to "north", "type" to "left"))
        assertEquals(place(level(E to s("waxed_copper_chest", "facing" to "north")), "waxed_oxidized_copper_chest"), s("waxed_copper_chest", "facing" to "north", "type" to "left"))
    }

    fun stacking() {
        assertValues(place(level(P to s("snow", "layers" to "3"), B to stone), "snow", click(P, Directions.UP)), "layers" to "4")
        assertValues(place(level(P to s("candle", "candles" to "2"), B to stone), "candle", click(P, Directions.UP)), "candles" to "3")
        assertValues(place(level(P to s("sea_pickle", "pickles" to "1", "waterlogged" to "true"), B to stone), "sea_pickle", click(P, Directions.UP)), "pickles" to "2", "waterlogged" to "true")
        assertValues(place(level(B to s("grass_block")), "pink_petals"), "facing" to "north")
        assertValues(place(level(P to s("pink_petals", "flower_amount" to "2", "facing" to "east"), B to s("grass_block")), "pink_petals", click(P, Directions.UP)), "flower_amount" to "3", "facing" to "east")
        assertEquals(context(level(P to s("candle", "candles" to "4")), "candle", click(P, Directions.UP)).replacing, false)
        assertEquals(context(level(P to s("candle", "candles" to "2"), B to stone), "candle", click(P, Directions.UP), sneaking = true).replacing, false)
        assertValues(place(level(P to waterSource), "sea_pickle"), "pickles" to "1", "waterlogged" to "true")
    }

    fun `fluid bound and grown plants`() {
        val kelp = level(P to waterSource, A to s("kelp"))
        assertEquals(place(kelp, "kelp"), s("kelp_plant"))
        assertEquals(kelp.draws, emptyList<Int>())
        val water = level(P to waterSource, A to waterSource)
        assertEquals(place(water, "kelp"), s("kelp", "age" to "13"))
        assertEquals(water.draws, listOf(25))
        val flowing = level(P to s("water", "level" to "2"))
        assertNull(place(flowing, "kelp"))
        assertEquals(flowing.draws, emptyList<Int>())
        assertEquals(place(level(B to s("sand")), "bamboo"), s("bamboo_sapling"))
        assertEquals(place(level(B to s("bamboo", "age" to "1")), "bamboo"), s("bamboo", "age" to "1"))
        assertEquals(place(level(B to s("bamboo_sapling")), "bamboo"), s("bamboo", "age" to "0"))
        assertNull(place(level(B to s("sand"), P to waterSource), "bamboo"))
        assertValues(place(level(B to s("dirt")), "mangrove_propagule"), "age" to "4", "hanging" to "false")
        assertValues(place(level(B to s("big_dripleaf_stem", "facing" to "east")), "big_dripleaf"), "facing" to "east")
        val dry = level()
        assertEquals(place(dry, "tube_coral_block"), s("tube_coral_block"))
        assertEquals(dry.draws, listOf(40))
        val wet = level(E to waterSource)
        place(wet, "tube_coral_block")
        assertEquals(wet.draws, emptyList<Int>())
        assertNull(place(level(B to stone), "seagrass"))
    }

    fun scaffolding() {
        fun scaffold(distance: Int = 0) = s("scaffolding", "distance" to distance.toString())
        fun target(level: Level, click: Click, sneaking: Boolean = false) = context(level, "scaffolding", click, sneaking = sneaking).let { BlockPlacement.scaffold(level, it) }
        target(level(P to scaffold(), S to scaffold()), click(P, Directions.UP))!!.let {
            assertEquals(it.position, BlockPosition(0, 64, 2))
            assertEquals(it.face, Directions.SOUTH)
        }
        target(level(P to scaffold(), A to scaffold(), BlockPosition(0, 66, 0) to scaffold()), click(P, Directions.NORTH))!!.let {
            assertEquals(it.position, BlockPosition(0, 67, 0))
            assertEquals(it.face, Directions.UP)
        }
        target(level(P to scaffold()), click(P, Directions.EAST), sneaking = true)!!.let {
            assertEquals(it.position, E)
            assertEquals(it.face, Directions.EAST)
            assertEquals(it.hit, Vec3d(2.0, 64.5, 0.5))
        }
        assertNull(target(level(P to scaffold(), *(1..7).map { BlockPosition(0, 64, it) to scaffold(1) }.toTypedArray()), click(P, Directions.UP)))
        assertEquals(target(level(P to scaffold(), *(1..6).map { BlockPosition(0, 64, it) to scaffold(1) }.toTypedArray()), click(P, Directions.UP))!!.position, BlockPosition(0, 64, 7))
        assertNull(target(level(E to s("oak_fence")), click(E, Directions.WEST)))
        assertEquals(place(level(B to stone), "scaffolding"), scaffold(0))
        assertEquals(place(level(E to scaffold(2)), "scaffolding", click(W, Directions.EAST)), s("scaffolding", "distance" to "3", "bottom" to "true"))
    }

    fun `operator items`() {
        assertNull(place(level(), "command_block"))
        assertValues(place(level(), "command_block", operator = true, pitch = 90.0f), "facing" to "up")
        assertNull(place(level(), "structure_block"))
        val stack = ItemStack(registries.item[minecraft("test_block")]!!, components = ItemComponents(added = mapOf(minecraft("block_state") to listOf(mapOf("name" to "mode", "value" to "fail")))))
        assertValues(place(level(), "test_block", operator = true, stack = stack), "mode" to "fail")
    }

    fun `placed reactions`() {
        val level = level()
        fun context(block: String) = context(level, block, top())
        val door = place(level, "oak_door")!!
        assertEquals(BlockPlacement.reactions(level, context("oak_door"), door), listOf(A to door.withValue("half", "upper")))
        assertEquals(BlockPlacement.reactions(level, context("sunflower"), s("sunflower")), listOf(A to s("sunflower", "half" to "upper")))
        assertEquals(BlockPlacement.reactions(level, context("small_dripleaf"), s("small_dripleaf")), emptyList<Pair<BlockPosition, BlockState>>())
        val bed = s("red_bed", "facing" to "south")
        assertEquals(BlockPlacement.reactions(level, context("red_bed"), bed), listOf(S to s("red_bed", "facing" to "south", "part" to "head")))
    }

    fun `pre-write`() {
        val water = level(A to waterSource)
        assertEquals(BlockPlacement.preWrite(water, context(water, "small_dripleaf", top()), s("small_dripleaf")), A to waterSource)
        assertEquals(BlockPlacement.preWrite(level(), context(level(), "small_dripleaf", top()), s("small_dripleaf")), A to null)
        assertEquals(BlockPlacement.preWrite(level(), context(level(), "oak_door", top()), s("oak_door")), A to null)
        assertNull(BlockPlacement.preWrite(level(), context(level(), "pitcher_plant", top()), s("pitcher_plant")))
    }

    fun `tripwire hook reaction`() {
        val hook = s("tripwire_hook", "facing" to "south")
        val wires = (1..3).map { BlockPosition(0, 64, it) to s("tripwire") }.toTypedArray()
        val full = level(N to stone, *wires, BlockPosition(0, 64, 4) to s("tripwire_hook", "facing" to "north"))
        val writes = BlockPlacement.reactions(full, context(full, "tripwire_hook", side(Directions.SOUTH)), hook).toMap()
        assertEquals(writes[BlockPosition(0, 64, 4)], s("tripwire_hook", "facing" to "north", "attached" to "true"))
        assertEquals(writes[P], s("tripwire_hook", "facing" to "south", "attached" to "true"))
        for (z in 1..3) assertEquals(writes[BlockPosition(0, 64, z)], s("tripwire", "attached" to "true"))
        val near = level(N to stone, S to s("tripwire_hook", "facing" to "north"))
        val close = BlockPlacement.reactions(near, context(near, "tripwire_hook", side(Directions.SOUTH)), hook).toMap()
        assertEquals(close, mapOf(S to s("tripwire_hook", "facing" to "north"), P to hook))
        val gap = level(N to stone, S to s("tripwire"), BlockPosition(0, 64, 3) to s("tripwire_hook", "facing" to "north"))
        val broken = BlockPlacement.reactions(gap, context(gap, "tripwire_hook", side(Directions.SOUTH)), hook).toMap()
        assertEquals(broken, mapOf(BlockPosition(0, 64, 3) to s("tripwire_hook", "facing" to "north"), P to hook))
    }

    fun `jukebox reaction`() {
        val level = level()
        val stack = ItemStack(registries.item[minecraft("jukebox")]!!, components = ItemComponents(added = mapOf(minecraft("block_entity_data") to mapOf("block_entity_type" to 0, "data" to mapOf("RecordItem" to mapOf("id" to "minecraft:music_disc_cat"))))))
        assertEquals(BlockPlacement.reactions(level, context(level, "jukebox", top(), stack = stack), s("jukebox")), listOf(P to s("jukebox", "has_record" to "true")))
        assertEquals(BlockPlacement.reactions(level, context(level, "jukebox", top()), s("jukebox")), emptyList<Pair<BlockPosition, BlockState>>())
    }

    fun `no tags received`() {
        assertValues(place(level(E to s("cobblestone_wall"), tags = null), "glass_pane"), "east" to "false")
        assertNull(place(level(B to s("sand"), tags = null), "bamboo"))
        assertValues(place(level(N to s("oak_log"), tags = null), "oak_leaves"), "distance" to "7")
    }

    fun `dirt path lift`() {
        val session = InteractionSpecUtil.create().session
        val low = session.entity(AABB(0.2, 63.5, 0.2, 0.8, 65.3, 0.8), Vec3d(0.5, 63.5, 0.5), 10)
        val feet = session.entity(AABB(0.2, 64.0, 0.2, 0.8, 65.8, 0.8), Vec3d(0.5, 64.0, 0.5), 11)
        val high = session.entity(AABB(0.2, 64.95, 0.2, 0.8, 65.5, 0.8), Vec3d(0.5, 64.95, 0.5), 12)
        val below = session.entity(AABB(0.2, 63.0, 0.2, 0.8, 64.9, 0.8), Vec3d(0.5, 63.0, 0.5), 13)
        BlockPlacement.WorldLevel(session.world).lift(P)
        assertEquals(low.physics.position.y, 63.5, 1.0E-9)
        assertEquals(feet.physics.position.y, 65.0, 1.0E-9)
        assertEquals(high.physics.position.y, 65.0, 1.0E-9)
        assertEquals(below.physics.position.y, 63.0, 1.0E-9)
    }

    fun `dirt path lift moves flat boxes in the top sixteenth`() {
        val session = InteractionSpecUtil.create().session
        val display = session.spawn(TextDisplayEntity, Vec3d(0.5, 64.95, 0.5), 10)
        val marker = session.spawn(Marker, Vec3d(0.25, 64.99, 0.75), 11)
        val stand = session.spawn(ArmorStand, Vec3d(0.75, 64.94, 0.25), 12)
        stand.data[ArmorStand.FLAGS_DATA] = 0x10
        val edge = session.spawn(TextDisplayEntity, Vec3d(0.5, 64.9375, 0.5), 13)
        val outside = session.spawn(Marker, Vec3d(1.0, 64.95, 0.5), 14)
        for (entity in listOf(display, marker, stand, edge, outside)) assertEquals(entity.physics.aabb, AABB(entity.physics.position, entity.physics.position))
        BlockPlacement.WorldLevel(session.world).lift(P)
        assertEquals(display.physics.position.y, 65.0, 1.0E-9)
        assertEquals(marker.physics.position.y, 65.0, 1.0E-9)
        assertEquals(stand.physics.position.y, 65.0, 1.0E-9)
        assertEquals(edge.physics.position.y, 64.9375, 1.0E-9)
        assertEquals(outside.physics.position.y, 64.95, 1.0E-9)
    }

    private fun BlockState.withValue(key: String, value: String): BlockState {
        val property = properties.keys.first { it.name == key }
        return withProperties(property to (block.states as PropertyStateManager).value(property, value)!!)
    }

    private fun modern(yaw: Float = 0.0f): LocalPlayerEntity = InteractionSpecUtil.create(yaw = yaw).apply {
        session.registries.parent = registries
        session.tags = vanilla
        forceTeleport(Vec3d(8.5, 64.0, 8.5))
        physics.forceSetRotation(EntityRotation(yaw, 0.0f))
    }

    private fun LocalPlayerEntity.use(position: BlockPosition, face: Directions, item: String, stack: ItemStack = ItemStack(registries.item[minecraft(item)]!!)) {
        items.inventory[Hands.MAIN] = stack
        val target = BlockTarget(position.center + Vec3d(face.vectord.x * 0.5, face.vectord.y * 0.5, face.vectord.z * 0.5), 1.0, face, session.world[position]!!, null, position)
        session.world.predictions.predict { session.camera.interactions.use.predictions.useOn(target, Hands.MAIN, stack) }
    }

    fun `client placement pipeline`() {
        val player = modern()
        val world = player.session.world
        world.neighborShapeUpdater = ShapeUpdates.UPDATER
        world[B] = stone
        player.use(B, Directions.UP, "oak_door")
        assertEquals(world[P], s("oak_door", "facing" to "south", "hinge" to "left"))
        assertEquals(world[A], s("oak_door", "facing" to "south", "hinge" to "left", "half" to "upper"))
        world[P] = null
        world[A] = null
        player.use(B, Directions.UP, "red_bed")
        assertEquals(world[P], s("red_bed", "facing" to "south"))
        assertEquals(world[S], s("red_bed", "facing" to "south", "part" to "head"))
        world[P] = null
        world[S] = null
        world[E] = s("chest", "facing" to "north")
        player.physics.forceSetRotation(EntityRotation(0.0f, 0.0f))
        player.use(B, Directions.UP, "chest")
        assertEquals(world[P], s("chest", "facing" to "north", "type" to "left"))
        assertEquals(world[E], s("chest", "facing" to "north", "type" to "right"))
        world[P] = null
        world[E] = s("waxed_copper_chest", "facing" to "north")
        player.use(B, Directions.UP, "oxidized_copper_chest")
        assertEquals(world[P], s("copper_chest", "facing" to "north", "type" to "left"))
        assertEquals(world[E], s("copper_chest", "facing" to "north", "type" to "right"))
        world[P] = null
        world[E] = null
        world[B] = s("clay")
        world[P] = waterSource
        world[A] = waterSource
        player.use(B, Directions.UP, "small_dripleaf")
        assertEquals(world[P], s("small_dripleaf", "facing" to "north", "waterlogged" to "true"))
        assertEquals(world[A], waterSource)
        world[A] = null
        world[P] = null
        world[B] = s("grass_block")
        player.use(B, Directions.UP, "sunflower")
        assertEquals(world[P], s("sunflower"))
        assertEquals(world[A], s("sunflower", "half" to "upper"))
        world[P] = null
        world[A] = null
        world[B] = stone
        player.use(B, Directions.UP, "command_block")
        assertNull(world[P])
        val top = BlockPosition(0, world.dimension.maxY, 0)
        world[top] = stone
        player.use(top, Directions.UP, "stone")
        assertNull(world[top + Directions.UP])
    }

    private companion object {
        val P = BlockPosition(0, 64, 0)
        val B = BlockPosition(0, 63, 0)
        val A = BlockPosition(0, 65, 0)
        val N = BlockPosition(0, 64, -1)
        val S = BlockPosition(0, 64, 1)
        val E = BlockPosition(1, 64, 0)
        val W = BlockPosition(-1, 64, 0)
        val WOODS = listOf("oak", "spruce", "birch", "acacia", "cherry", "jungle", "dark_oak", "pale_oak", "crimson", "warped", "mangrove", "bamboo", "poplar")
        val COLORS = listOf("white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black")
        val COPPER = listOf("", "exposed_", "weathered_", "oxidized_").let { it + it.map { "waxed_$it" } }
    }
}
