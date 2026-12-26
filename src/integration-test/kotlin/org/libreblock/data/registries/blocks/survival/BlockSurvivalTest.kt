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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.blocks.BlockStateTestUtil.state
import org.libreblock.data.registries.blocks.placement.BlockPlacement
import org.libreblock.data.registries.blocks.shapes.MovingPiston
import org.libreblock.data.registries.blocks.shapes.ShapeContext
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.updates.ShapeUpdates
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.BlockPredicates
import org.libreblock.data.registries.item.items.block.PlaceableItem
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPositionUtil.center
import org.libreblock.input.interaction.InteractionSpecUtil
import org.libreblock.input.interaction.use.UseHandler
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.annotations.Test
import kotlin.math.max

/** block/survival test vectors. */
@Test(groups = ["block"])
class BlockSurvivalTest {
    private val registries: Registries get() = CreativeTestUtil.vanilla

    private class Level(override val registries: Registries, override val tags: TagManager?) : BlockPredicates.Level, ShapeUpdates.Level {
        val blocks = HashMap<BlockPosition, BlockState>()
        override val maxY get() = 319
        var sky = 15
        var light = 0
        var lid = 0.0
        var moving: MovingPiston? = null
        override val minY get() = -64
        override val height get() = 384
        override val seaLevel get() = 63
        override fun get(position: BlockPosition) = blocks[position]
        override fun rawLight(position: BlockPosition) = max(sky, light)
        override fun shapeContext(position: BlockPosition) = ShapeContext(lid = lid, movingPiston = moving)
        override fun surface(heightmap: Int, x: Int, z: Int): Int? = null
        override fun biome(position: BlockPosition) = null
        override fun obstructed(box: AABB) = false
    }

    private fun s(name: String, vararg properties: Pair<String, String>) = registries.state(name, *properties)

    private fun level(vararg blocks: Pair<BlockPosition, BlockState>, tags: TagManager? = vanilla, sky: Int = 15, light: Int = 0, lid: Double = 0.0, moving: MovingPiston? = null) = Level(registries, tags).also {
        it.blocks += blocks
        it.sky = sky
        it.light = light
        it.lid = lid
        it.moving = moving
    }

    private fun check(state: BlockState, expected: Boolean, vararg blocks: Pair<BlockPosition, BlockState>, tags: TagManager? = vanilla, sky: Int = 15, light: Int = 0, lid: Double = 0.0, moving: MovingPiston? = null) {
        assertEquals(BlockSurvival.survives(level(*blocks, tags = tags, sky = sky, light = light, lid = lid, moving = moving), P, state), expected, "$state with ${blocks.toList()}")
    }

    private val vanilla: TagManager by lazy {
        val substrate = listOf("dirt", "coarse_dirt", "rooted_dirt", "mud", "muddy_mangrove_roots", "moss_block", "pale_moss_block", "grass_block", "podzol", "mycelium")
        val vegetation = substrate + "farmland"
        val sands = listOf("sand", "red_sand", "suspicious_sand")
        val gates = WOODS.map { "${it}_fence_gate" }
        val nether = vegetation + listOf("crimson_nylium", "warped_nylium", "soul_soil")
        val blocks = mapOf(
            "supports_vegetation" to vegetation,
            "supports_wither_rose" to vegetation + listOf("netherrack", "soul_sand", "soul_soil"),
            "supports_dry_vegetation" to sands + "terracotta" + COLORS.map { "${it}_terracotta" } + vegetation,
            "supports_crops" to listOf("farmland"),
            "supports_pumpkin_stem" to listOf("farmland"),
            "supports_melon_stem" to listOf("farmland"),
            "supports_nether_wart" to listOf("soul_sand"),
            "supports_nether_sprouts" to nether,
            "supports_warped_roots" to nether,
            "supports_crimson_roots" to nether,
            "supports_warped_fungus" to nether + "mycelium",
            "supports_crimson_fungus" to nether + "mycelium",
            "supports_azalea" to vegetation + "clay",
            "supports_mangrove_propagule" to vegetation + "clay",
            "supports_hanging_mangrove_propagule" to listOf("mangrove_leaves"),
            "supports_small_dripleaf" to listOf("clay", "moss_block"),
            "supports_big_dripleaf" to listOf("clay", "moss_block", "dirt", "grass_block", "podzol", "coarse_dirt", "mycelium", "rooted_dirt", "mud", "muddy_mangrove_roots", "farmland"),
            "supports_sugar_cane" to substrate + sands,
            "supports_sugar_cane_adjacently" to listOf("frosted_ice"),
            "supports_cactus" to sands,
            "supports_bamboo" to sands + substrate + listOf("bamboo", "bamboo_sapling", "gravel", "suspicious_gravel"),
            "supports_chorus_plant" to listOf("end_stone"),
            "supports_chorus_flower" to listOf("end_stone"),
            "supports_cocoa" to listOf("jungle_log", "jungle_wood", "stripped_jungle_log", "stripped_jungle_wood"),
            "supports_lily_pad" to listOf("ice", "brittle_ice", "frosted_ice"),
            "supports_frogspawn" to emptyList(),
            "support_override_cactus_flower" to listOf("cactus", "farmland"),
            "support_override_snow_layer" to listOf("honey_block", "soul_sand", "mud"),
            "cannot_support_snow_layer" to listOf("ice", "barrier"),
            "cannot_support_seagrass" to listOf("magma_block"),
            "cannot_support_kelp" to listOf("magma_block"),
            "maintains_farmland" to listOf("pumpkin_stem", "attached_pumpkin_stem", "melon_stem", "attached_melon_stem", "beetroots", "carrots", "potatoes", "torchflower_crop", "torchflower", "pitcher_crop", "wheat", "moving_piston") + gates,
            "unstable_bottom_center" to gates,
            "soul_fire_base_blocks" to listOf("soul_sand", "soul_soil"),
            "enables_bubble_column_push_up" to listOf("soul_sand"),
            "enables_bubble_column_drag_down" to listOf("magma_block"),
            "speleothems" to listOf("icicle", "pointed_dripstone", "sulfur_spike"),
            "wall_hanging_signs" to WOODS.map { "${it}_wall_hanging_sign" },
        )
        val fluids = mapOf("water" to "water", "lava" to "lava", "supports_lily_pad" to "water", "supports_frogspawn" to "water", "supports_sugar_cane_adjacently" to "water")
        TagManager(
            mapOf(
                MinecraftTagTypes.BLOCK to TagList(blocks.entries.associate { (tag, ids) -> minecraft(tag) to Tag(ids.mapNotNull { registries.block[minecraft(it)] }.toSet()) }),
                MinecraftTagTypes.FLUID to TagList(fluids.entries.associate { (tag, id) -> minecraft(tag) to Tag(setOf(registries.fluid[minecraft(id)]!!)) }),
            ).unsafeCast(),
        )
    }

    private val stone get() = s("stone")
    private val bottomSlab get() = s("stone_slab", "type" to "bottom")
    private val topSlab get() = s("stone_slab", "type" to "top")
    private val fence get() = s("oak_fence")
    private val hopper get() = s("hopper", "facing" to "down")
    private fun water(level: Int) = s("water", "level" to level.toString())

    fun `torches on supports`() {
        val torch = s("torch")
        check(torch, true, B to stone)
        check(torch, true, B to fence)
        check(torch, false, B to bottomSlab)
        check(torch, false, B to s("oak_leaves"))
        check(torch, false, B to hopper)
        check(torch, true, B to s("scaffolding"))
        check(torch, false, B to s("shulker_box", "facing" to "up"), lid = 1.0)
        check(torch, true, B to s("end_rod", "facing" to "up"))
        check(torch, false, B to s("iron_chain", "axis" to "x"))
        check(s("wall_torch", "facing" to "north"), true, S to stone)
        check(s("wall_torch", "facing" to "north"), false, N to stone)
    }

    fun `face sections ignore boxes outside the cell`() {
        val piston = MovingPiston(minecraft("sticky_piston"), mapOf("facing" to "north", "extended" to true), "north", false, true, 0.5)
        val support = S to s("moving_piston")
        check(s("wall_torch", "facing" to "north"), false, support, moving = piston)
        check(s("stone_button", "face" to "wall", "facing" to "north"), false, support, moving = piston)
        check(s("ladder", "facing" to "north"), false, support, moving = piston)
    }

    fun `rails, plates and redstone`() {
        val rail = s("rail")
        check(rail, true, B to hopper)
        check(rail, true, B to s("cauldron"))
        check(rail, false, B to fence)
        check(rail, true, B to topSlab)
        val plate = s("stone_pressure_plate")
        check(plate, true, B to fence)
        check(plate, true, B to hopper)
        check(plate, false, B to bottomSlab)
        val wire = s("redstone_wire")
        check(wire, true, B to hopper)
        check(wire, true, B to s("glass"))
        check(wire, false, B to bottomSlab)
        check(wire, false, B to fence)
        val repeater = s("repeater")
        check(repeater, false, B to fence)
        check(repeater, true, B to stone)
        check(repeater, true, B to hopper)
    }

    fun `soil plants`() {
        check(s("wheat"), true, B to s("farmland"), sky = 8)
        check(s("wheat"), false, B to s("farmland"), sky = 7)
        check(s("beetroots"), true, B to s("farmland"), sky = 0, light = 9)
        check(s("wheat"), false, B to s("dirt"))
        check(s("poppy"), true, B to s("grass_block"))
        check(s("poppy"), false, B to s("sand"))
        check(s("poppy"), false, B to s("netherrack"))
        check(s("wither_rose"), true, B to s("netherrack"))
        check(s("wither_rose"), false, B to stone)
        check(s("dead_bush"), true, B to s("red_terracotta"))
        check(s("dead_bush"), false, B to stone)
        check(s("pumpkin_stem"), true, B to s("farmland"))
        check(s("pumpkin_stem"), false, B to s("dirt"))
        check(s("attached_melon_stem", "facing" to "east"), true, B to s("farmland"))
        check(s("attached_melon_stem", "facing" to "east"), false, B to s("grass_block"))
        check(s("nether_wart"), true, B to s("soul_sand"))
        check(s("nether_wart"), false, B to s("soul_soil"))
        check(s("nether_sprouts"), true, B to s("crimson_nylium"))
        check(s("nether_sprouts"), false, B to s("netherrack"))
        check(s("warped_roots"), true, B to s("soul_soil"))
        check(s("warped_roots"), false, B to s("soul_sand"))
        check(s("crimson_fungus"), true, B to s("warped_nylium"))
        check(s("crimson_fungus"), false, B to s("soul_sand"))
        check(s("azalea"), true, B to s("clay"))
        check(s("azalea"), false, B to s("sand"))
        check(s("mangrove_propagule", "hanging" to "false"), true, B to s("clay"))
        check(s("poppy"), false, B to s("clay"))
        check(s("mangrove_propagule", "hanging" to "false"), false, B to s("sand"))
        check(s("mangrove_propagule", "hanging" to "true"), true, A to s("mangrove_leaves"))
        check(s("mangrove_propagule", "hanging" to "true"), false, A to s("oak_leaves"))
    }

    fun `upper halves`() {
        val lilac = s("lilac", "half" to "upper")
        check(lilac, true, B to s("lilac", "half" to "lower"))
        check(lilac, false, B to s("rose_bush", "half" to "lower"))
        check(lilac, false, B to s("lilac", "half" to "upper"))
        check(s("tall_seagrass", "half" to "upper"), true, B to s("tall_seagrass", "half" to "lower"))
        check(s("tall_seagrass", "half" to "upper"), false, B to s("seagrass"))
        check(s("oak_door", "half" to "upper"), true, B to s("oak_door", "half" to "lower"))
        check(s("oak_door", "half" to "upper"), false, B to s("spruce_door"))
        check(s("oak_door", "half" to "lower"), true, B to stone)
        check(s("oak_door", "half" to "lower"), false, B to bottomSlab)
    }

    fun `sugar cane`() {
        val cane = s("sugar_cane")
        check(cane, true, B to s("sand"), BlockPosition(1, 63, 0) to water(3))
        check(cane, false, B to s("sand"), BlockPosition(1, 63, 1) to water(0))
        check(cane, true, B to s("sand"), BlockPosition(-1, 63, 0) to s("frosted_ice"))
        check(cane, true, B to cane)
    }

    fun cactus() {
        val cactus = s("cactus")
        val sand = B to s("sand")
        check(cactus, true, sand)
        check(cactus, false, sand, N to stone)
        check(cactus, true, sand, N to s("torch"))
        check(cactus, false, sand, N to s("glass_pane"))
        check(cactus, false, sand, A to water(0))
        check(cactus, true, sand, A to s("oak_slab", "waterlogged" to "true"))
        check(cactus, false, sand, E to s("lava", "level" to "4"))
        check(s("cactus_flower"), true, B to cactus)
        check(s("cactus_flower"), true, B to fence)
        check(s("cactus_flower"), false, B to bottomSlab)
    }

    fun `bamboo and growing plants`() {
        check(s("bamboo"), true, B to s("gravel"))
        check(s("bamboo"), false, B to stone)
        check(s("kelp"), false, B to s("magma_block"))
        check(s("kelp"), true, B to stone)
        check(s("kelp"), true, B to s("kelp_plant"))
        check(s("weeping_vines"), true, A to s("netherrack"))
        check(s("weeping_vines"), true, A to s("weeping_vines_plant"))
        check(s("weeping_vines"), false)
    }

    fun vines() {
        val up = s("vine", "up" to "true")
        check(up, true, A to stone)
        check(up, false, A to bottomSlab)
        check(up, true, A to topSlab)
        val north = s("vine", "north" to "true")
        check(north, true, A to s("vine", "north" to "true"))
        check(north, false, A to s("vine", "east" to "true"))
        check(s("glow_lichen", "down" to "true"), true, B to s("oak_leaves"))
        check(s("glow_lichen", "down" to "true", "north" to "true"), false, B to stone)
        check(s("glow_lichen"), false)
    }

    fun snow() {
        val snow = s("snow")
        check(snow, true, B to stone)
        check(snow, false, B to s("ice"))
        check(snow, true, B to s("soul_sand"))
        check(snow, true, B to s("snow", "layers" to "8"))
        check(snow, false, B to s("snow", "layers" to "7"))
        check(snow, true, B to s("oak_leaves"))
        check(snow, false, B to s("farmland"))
    }

    fun scaffolding() {
        fun distance(vararg blocks: Pair<BlockPosition, BlockState>) = BlockSurvival.scaffoldingDistance(level(*blocks), P)
        fun scaffold(distance: Int) = s("scaffolding", "distance" to distance.toString())
        assertEquals(distance(B to stone), 0)
        assertEquals(distance(E to scaffold(5)), 6)
        assertEquals(distance(E to scaffold(6)), 7)
        assertEquals(distance(B to scaffold(6), W to scaffold(2)), 3)
        check(s("scaffolding"), true, B to stone)
        check(s("scaffolding"), true, E to scaffold(5))
        check(s("scaffolding"), false, E to scaffold(6))
        check(s("scaffolding"), true, B to scaffold(6), W to scaffold(2))
    }

    fun chorus() {
        val flower = s("chorus_flower")
        val plant = s("chorus_plant")
        check(flower, true, W to plant)
        check(flower, false, W to plant, E to plant)
        check(flower, false, W to plant, N to stone)
        check(flower, true, B to s("end_stone"), N to stone, S to stone, E to stone, W to stone)
        check(plant, true, W to plant, BlockPosition(-1, 63, 0) to s("end_stone"))
        check(plant, false, A to stone, B to stone, W to plant, BlockPosition(-1, 63, 0) to s("end_stone"))
    }

    fun `hanging blocks`() {
        val lantern = s("lantern", "hanging" to "true")
        check(lantern, true, A to fence)
        check(lantern, false, A to s("oak_fence_gate", "open" to "false"))
        check(lantern, true, A to bottomSlab)
        val sign = s("oak_hanging_sign")
        check(sign, true, A to fence)
        check(sign, true, A to bottomSlab)
        check(sign, false, A to s("oak_leaves"))
        check(s("oak_wall_hanging_sign", "facing" to "north"), true)
        check(s("spore_blossom"), true, A to stone)
        check(s("spore_blossom"), false, A to stone, P to water(0))
        check(s("hanging_roots"), true, A to stone)
        check(s("hanging_roots"), false, A to fence)
        val moss = s("pale_hanging_moss")
        check(moss, true, A to s("oak_leaves"))
        check(moss, true, A to bottomSlab)
        check(moss, false, A to topSlab)
        check(moss, true, A to moss)
        check(s("amethyst_cluster", "facing" to "down"), true, A to stone)
        check(s("amethyst_cluster", "facing" to "down"), false, A to topSlab)
    }

    fun `buttons, levers and bells`() {
        check(s("lever", "face" to "ceiling"), true, A to stone)
        check(s("lever", "face" to "ceiling"), false, A to topSlab)
        check(s("lever", "face" to "floor"), true, B to topSlab)
        check(s("lever", "face" to "floor"), false, B to bottomSlab)
        check(s("lever", "face" to "wall", "facing" to "east"), true, W to stone)
        check(s("lever", "face" to "wall", "facing" to "east"), false, E to stone)
        check(s("stone_button", "face" to "floor"), true, B to stone)
        check(s("stone_button", "face" to "floor"), false, B to fence)
        check(s("stone_button", "face" to "wall", "facing" to "north"), true, S to stone)
        check(s("stone_button", "face" to "wall", "facing" to "north"), false, N to stone)
        check(s("stone_button", "face" to "ceiling"), true, A to stone)
        check(s("stone_button", "face" to "ceiling"), false, A to topSlab)
        check(s("bell", "attachment" to "single_wall", "facing" to "east"), true, E to stone)
        check(s("bell", "attachment" to "double_wall", "facing" to "east"), false, W to stone)
        check(s("bell", "attachment" to "ceiling"), true, A to fence)
        check(s("bell", "attachment" to "floor"), false, B to fence)
    }

    fun `wall attached`() {
        check(s("cocoa", "facing" to "east"), true, E to s("jungle_log"))
        check(s("cocoa", "facing" to "east"), false, E to s("oak_log"))
        for (name in listOf("tube_coral_wall_fan", "ladder", "shelf_mushroom")) {
            check(s(name, "facing" to "north"), true, S to stone)
            check(s(name, "facing" to "north"), false, N to stone)
        }
        check(s("tripwire_hook", "facing" to "north"), true, S to stone)
        check(s("tripwire_hook", "facing" to "north"), false, S to fence)
        for (name in listOf("oak_wall_sign", "white_wall_banner")) {
            check(s(name, "facing" to "north"), true, S to s("glass"))
            check(s(name, "facing" to "north"), false, S to s("white_carpet"))
        }
    }

    fun `speleothems, corals and water plants`() {
        val up = s("pointed_dripstone", "vertical_direction" to "up")
        check(up, true, B to up)
        check(up, false, B to s("pointed_dripstone", "vertical_direction" to "down"))
        check(up, false, B to s("icicle", "vertical_direction" to "up"))
        check(s("sea_pickle"), true, B to fence)
        check(s("sea_pickle"), false, B to bottomSlab)
        check(s("tube_coral"), true, B to stone)
        check(s("tube_coral"), false, B to bottomSlab)
        check(s("dead_brain_coral_fan"), true, B to topSlab)
        check(s("dead_brain_coral_fan"), false, B to fence)
        val lower = s("tall_seagrass", "half" to "lower")
        check(lower, true, B to stone, P to water(0))
        check(lower, false, B to stone, P to water(1))
        check(lower, false, B to s("magma_block"), P to water(0))
        check(s("seagrass"), true, B to stone)
        check(s("seagrass"), false, B to s("magma_block"))
        check(s("leaf_litter"), true, B to stone)
        check(s("leaf_litter"), false, B to s("farmland"))
        check(s("big_dripleaf"), true, B to s("big_dripleaf"))
        check(s("big_dripleaf"), false, B to stone)
        check(s("big_dripleaf_stem"), true, B to s("dirt"), A to s("big_dripleaf"))
        check(s("big_dripleaf_stem"), false, B to s("dirt"))
        check(s("big_dripleaf_stem"), false, B to s("big_dripleaf"), A to s("big_dripleaf"))
        val dripleaf = s("small_dripleaf", "half" to "lower", "waterlogged" to "true")
        check(dripleaf, true, B to s("dirt"), P to dripleaf)
        val dry = s("small_dripleaf", "half" to "lower", "waterlogged" to "false")
        check(dry, false, B to s("dirt"), P to dry)
        check(s("lily_pad"), true, B to water(0))
        check(s("lily_pad"), false, B to water(2))
        check(s("lily_pad"), true, B to s("ice"))
        check(s("lily_pad"), false, B to water(0), P to water(0))
        check(s("frogspawn"), false, B to s("ice"))
        check(s("bubble_column"), true, B to s("magma_block"))
        check(s("bubble_column"), false, B to stone)
    }

    fun `mushrooms, fire and candles`() {
        check(s("brown_mushroom"), true, B to stone)
        check(s("brown_mushroom"), false, B to hopper)
        check(s("brown_mushroom"), false, B to bottomSlab)
        check(s("fire"), true, W to s("oak_planks"))
        check(s("fire"), false, W to s("oak_stairs", "waterlogged" to "true"))
        check(s("soul_fire"), true, B to s("soul_soil"))
        check(s("soul_fire"), false, B to s("netherrack"))
        check(s("candle"), true, B to fence)
        check(s("candle"), false, B to hopper)
        check(s("cake"), true, B to bottomSlab)
        check(s("cake"), false, B to s("torch"))
        check(s("candle_cake"), true, B to stone)
        check(s("candle_cake"), false, B to s("torch"))
    }

    fun `soils below blocks`() {
        check(s("dirt_path"), true, A to s("oak_fence_gate"))
        check(s("dirt_path"), false, A to stone)
        check(s("dirt_path"), false, A to s("oak_sign"))
        check(s("farmland"), true, A to s("wheat"))
        check(s("farmland"), false, A to bottomSlab)
        check(s("farmland"), true, A to s("white_carpet"))
    }

    fun `piston heads`() {
        val head = s("piston_head", "facing" to "up", "type" to "normal")
        check(head, true, B to s("piston", "extended" to "true", "facing" to "up"))
        check(head, false, B to s("sticky_piston", "extended" to "true", "facing" to "up"))
        check(head, true, B to s("moving_piston", "facing" to "up"))
    }

    fun `carpets and signs`() {
        check(s("white_carpet"), true, B to s("torch"))
        check(s("white_carpet"), false, B to s("cave_air"))
        check(s("pale_moss_carpet", "bottom" to "false"), true, B to s("pale_moss_carpet", "bottom" to "true"))
        check(s("pale_moss_carpet", "bottom" to "false"), false, B to s("pale_moss_carpet", "bottom" to "false"))
        check(s("oak_sign"), true, B to s("glass"))
        check(s("oak_sign"), false, B to s("white_carpet"))
    }

    fun `unloaded chunk reads as void air`() {
        val player = modern()
        val level = BlockSurvival.WorldLevel(player.session.world)
        val far = BlockPosition(4096, 64, 4096)
        assertEquals(BlockSurvival.survives(level, far, s("torch")), false)
        player.session.tags = TagManager(mapOf(
            MinecraftTagTypes.BLOCK to TagList(mapOf(
                minecraft("soul_fire_base_blocks") to Tag(setOf(registries.block[minecraft("void_air")]!!)),
            )),
        ).unsafeCast())
        assertEquals(BlockSurvival.survives(level, far, s("soul_fire")), true)
        assertEquals(BlockSurvival.survives(level, BlockPosition(0, 400, 0), s("soul_fire")), true)
        assertEquals(BlockSurvival.survives(level, P, s("soul_fire")), false)
        player.session.tags = TagManager(mapOf(
            MinecraftTagTypes.BLOCK to TagList(mapOf(
                minecraft("soul_fire_base_blocks") to Tag(setOf(registries.block[minecraft("air")]!!)),
            )),
        ).unsafeCast())
        assertEquals(BlockSurvival.survives(level, P, s("soul_fire")), true)
    }

    fun `no tags received`() {
        check(s("tall_seagrass", "half" to "lower"), false, B to stone, P to water(0), tags = null)
        check(s("spore_blossom"), true, A to stone, P to water(0), tags = null)
        check(s("cactus"), false, B to s("sand"), E to s("lava"), tags = null)
        check(s("cactus"), true, B to s("cactus"), E to s("lava"), tags = null)
        val dripleaf = s("small_dripleaf", "half" to "lower", "waterlogged" to "true")
        check(dripleaf, false, B to s("dirt"), P to dripleaf, tags = null)
    }

    fun `would survive predicate`() {
        val predicate = mapOf("type" to "minecraft:would_survive", "state" to mapOf("id" to "minecraft:torch"), "offset" to listOf(0, 1, 0))
        assertEquals(BlockPredicates.test(predicate, level(P to stone), P), true)
        assertEquals(BlockPredicates.test(predicate, level(), P), false)
    }

    fun `standing and wall forms`() {
        val torch = s("torch")
        assertEquals(BlockSurvival.wallForm(registries, torch), s("wall_torch") to Directions.DOWN)
        val player = modern()
        val item = registries.item[minecraft("torch")] as PlaceableItem
        val stack = ItemStack(registries.item[minecraft("torch")]!!)
        player.physics.forceSetRotation(EntityRotation(180.0f, 0.0f))
        player.session.world[B] = stone
        player.session.world[N] = stone
        val level = BlockPlacement.WorldLevel(player.session.world)
        val north = item.context(player, player.target(N, Directions.SOUTH), stack)!!
        assertEquals(north.looking[0], Directions.NORTH)
        assertEquals(BlockPlacement.state(level, north, torch), s("wall_torch", "facing" to "south"))
        assertEquals(BlockPlacement.state(level, item.context(player, player.target(B, Directions.UP), stack)!!, torch), torch)
        player.session.world[B] = null
        player.session.world[N] = s("glass_pane")
        assertNull(BlockPlacement.state(level, north, torch))
        assertEquals(BlockSurvival.wallForm(registries, s("oak_hanging_sign"))!!.let { it.first.block.identifier.path to it.second }, "oak_wall_hanging_sign" to Directions.UP)
        assertEquals(BlockSurvival.wallForm(registries, s("skeleton_skull"))!!.first.block.identifier.path, "skeleton_wall_skull")
    }

    private fun modern(): LocalPlayerEntity = InteractionSpecUtil.create().apply {
        session.registries.parent = registries
        session.tags = vanilla
    }

    private fun LocalPlayerEntity.target(position: BlockPosition, face: Directions) =
        BlockTarget(position.center + Vec3d(face.vectord.x * 0.5, face.vectord.y * 0.5, face.vectord.z * 0.5), 1.0, face, session.world[position]!!, null, position)

    fun `torch item places the wall form`() {
        val player = modern()
        val world = player.session.world
        world[B] = stone
        world[N] = stone
        val stack = ItemStack(registries.item[minecraft("torch")]!!)
        player.items.inventory[Hands.MAIN] = stack
        player.session.camera.interactions.use.predictions.useOn(player.target(N, Directions.SOUTH), Hands.MAIN, stack)
        assertEquals(world[P], s("wall_torch", "facing" to "south"))
        world[P] = null
        player.session.camera.interactions.use.predictions.useOn(player.target(B, Directions.UP), Hands.MAIN, stack)
        assertEquals(world[P], s("torch"))
    }

    fun `scaffolding item`() {
        val player = modern()
        val world = player.session.world
        val item = registries.item[minecraft("scaffolding")] as PlaceableItem
        val stack = ItemStack(registries.item[minecraft("scaffolding")]!!)
        val level = BlockPlacement.WorldLevel(world)
        fun place(target: BlockTarget) = BlockPlacement.scaffold(level, item.context(player, target, stack)!!)?.let { it.position to BlockPlacement.state(level, it, s("scaffolding")) }
        world[E] = fence
        assertNull(place(player.target(E, Directions.WEST)))
        world[B] = stone
        assertEquals(place(player.target(E, Directions.WEST)), P to s("scaffolding", "distance" to "0"))
        world[B] = null
        world[E] = null
        world[P] = s("scaffolding", "distance" to "6")
        assertEquals(place(player.target(P, Directions.NORTH)), A to s("scaffolding", "distance" to "6"))
    }

    fun `bucket pickup destroys what no longer survives`() {
        val level = level()
        for ((base, expected) in listOf("dirt" to false, "clay" to true)) {
            level.blocks[B] = s(base)
            level.blocks[P] = s("small_dripleaf", "half" to "lower", "waterlogged" to "false")
            assertEquals(BlockSurvival.survives(level, P, s("small_dripleaf", "half" to "lower", "waterlogged" to "true")), expected)
        }
        level.blocks.remove(B)
        level.blocks[P] = s("lantern", "hanging" to "false", "waterlogged" to "false")
        assertEquals(BlockSurvival.survives(level, P, s("lantern", "hanging" to "false", "waterlogged" to "true")), false)
    }

    fun `flint and steel places fire`() {
        val player = modern()
        val world = player.session.world
        val stack = ItemStack(registries.item[minecraft("flint_and_steel")]!!)
        world[B] = s("soul_soil")
        player.session.camera.interactions.use.predictions.useOn(player.target(B, Directions.UP), Hands.MAIN, stack)
        assertEquals(world[P], s("soul_fire"))
        world[P] = null
        world[B] = s("oak_leaves")
        world[N] = s("glass")
        player.session.camera.interactions.use.predictions.useOn(player.target(N, Directions.SOUTH), Hands.MAIN, stack)
        assertEquals(world[P], s("fire"))
        world[P] = null
        world[B] = null
        player.session.camera.interactions.use.predictions.useOn(player.target(N, Directions.SOUTH), Hands.MAIN, stack)
        assertNull(world[P])
    }

    fun `placing fire beside a fence predicts its attached face`() {
        val igniters = listOf("flint_and_steel", "fire_charge")
        val placed = igniters.map { name ->
            val player = modern()
            val session = player.session
            val world = session.world
            world[S + Directions.DOWN] = stone
            world[S] = s("acacia_fence")
            player.items.inventory[Hands.MAIN] = ItemStack(registries.item[minecraft(name)]!!)

            assertEquals(session.camera.interactions.use.useOn(player.target(S, Directions.NORTH), Hands.MAIN), UseHandler.Results.SUCCESS, name)
            assertNotNull(session.predictions[P], name)
            world[P]
        }
        assertEquals(placed, List(igniters.size) { s("fire", "south" to "true") })
    }

    fun `comparator without rigid support is removed`() {
        val player = modern()
        val world = player.session.world
        world[B] = hopper
        world[P] = s("comparator")
        world.reactToNeighbourChange(P, world[P]!!)
        assertEquals(world[P], s("comparator"))
        world[B] = fence
        world.reactToNeighbourChange(P, world[P]!!)
        assertNull(world[P])
    }

    fun `neighbour shape updates`() {
        val vine = s("vine", "north" to "true", "east" to "true")
        val level = level(N to stone)
        assertEquals(ShapeUpdates.update(level, P, vine, Directions.EAST, null), s("vine", "north" to "true"))
        assertEquals(ShapeUpdates.update(level, P, vine, Directions.DOWN, null), vine)
        assertNull(ShapeUpdates.update(level(), P, s("vine", "north" to "true"), Directions.NORTH, null))
        val lichen = s("glow_lichen", "down" to "true", "north" to "true")
        assertEquals(ShapeUpdates.update(level(B to stone), P, lichen, Directions.NORTH, null), s("glow_lichen", "down" to "true"))
        assertEquals(ShapeUpdates.update(level(B to stone), P, lichen, Directions.DOWN, stone), lichen)
        val upper = s("oak_door", "half" to "upper", "facing" to "east")
        val partner = s("spruce_door", "half" to "lower", "facing" to "west", "open" to "true")
        assertEquals(ShapeUpdates.update(level(), P, upper, Directions.DOWN, partner), s("spruce_door", "half" to "upper", "facing" to "west", "open" to "true"))
        assertNull(ShapeUpdates.update(level(), P, upper, Directions.DOWN, stone))
        val attached = s("attached_pumpkin_stem", "facing" to "east")
        assertEquals(ShapeUpdates.update(level(B to s("farmland")), P, attached, Directions.EAST, null), s("pumpkin_stem", "age" to "7"))
        assertEquals(ShapeUpdates.update(level(B to s("farmland")), P, attached, Directions.EAST, s("pumpkin")), attached)
        assertEquals(ShapeUpdates.update(level(B to s("farmland")), P, attached, Directions.WEST, null), attached)
    }

    fun `predicted writes update vines locally`() {
        val player = modern()
        val world = player.session.world
        world.neighborShapeUpdater = ShapeUpdates.UPDATER
        world[N] = stone
        world[E] = stone
        world[P] = s("vine", "north" to "true", "east" to "true")
        world.predictions.predict { world[E] = null }
        assertEquals(world[P], s("vine", "north" to "true"))
        world.predictions.predict { world[N] = null }
        assertEquals(world[P], s("vine", "north" to "true"))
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
    }
    fun `world level shape context and block entity create a missing block entity`() {
        val world = modern().session.world
        val position = BlockPosition(2, 64, 2)
        val state = s("shulker_box")
        world[position] = state
        world.chunks[position.chunkPosition]!![position.sectionHeight]!!.entities[position.inSectionPosition] = null
        BlockSurvival.WorldLevel(world).shapeContext(position)
        assertNotNull(world.getBlockEntityOrNull(position))
        world[position] = state
        world.chunks[position.chunkPosition]!![position.sectionHeight]!!.entities[position.inSectionPosition] = null
        assertNotNull(BlockSurvival.WorldLevel(world).blockEntity(position))
        val chest = s("chest")
        world[position] = chest
        world.chunks[position.chunkPosition]!![position.sectionHeight]!!.entities[position.inSectionPosition] = null
        world[AABB.BLOCK].getCollisionShape(position, chest, null)
        assertNull(world.getBlockEntityOrNull(position))
    }

}
