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

package org.libreblock.data.registries.blocks.updates

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BeehiveBlockEntity
import org.libreblock.data.entities.block.redstone.piston.PistonBlockEntity
import org.libreblock.data.entities.block.sulfur.PotentSulfurBlockEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.blocks.BlockStateTestUtil.state
import org.libreblock.data.registries.blocks.placement.BlockPlacement
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.manager.PropertyStateManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.world.World
import org.libreblock.data.world.blockevents.BlockEvents
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.interaction.InteractionSpecUtil
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.Random

/** block/shape-updates test vectors. */
@Test(groups = ["block"])
class ShapeUpdatesTest {
    private val registries: Registries get() = CreativeTestUtil.vanilla

    private class Level(override val registries: Registries, override val tags: TagManager?) : ShapeUpdates.Level {
        val blocks = HashMap<BlockPosition, BlockState>()
        val containers = HashSet<BlockPosition>()
        val draws = ArrayList<Int>()
        var floats = 0
        var bees = 0
        override val maxY get() = 319
        override fun get(position: BlockPosition) = blocks[position]
        override fun rawLight(position: BlockPosition) = 15
        override fun hasContainer(position: BlockPosition) = position in containers
        override fun flowerless(position: BlockPosition) = bees

        override fun float(): Float {
            floats++
            return 0.5f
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

    /** The level of the vectors: stone at (0, 63, 0), then [blocks] (null: air). */
    private fun level(vararg blocks: Pair<BlockPosition, BlockState?>, tags: TagManager? = vanilla) = Level(registries, tags).also {
        it.blocks[B] = stone
        for ((position, state) in blocks) if (state == null) it.blocks -= position else it.blocks[position] = state
    }

    /** update(state, d, N) at T; the changed position holds N unless [stale]. */
    private fun Level.update(state: BlockState, from: Directions, neighbour: BlockState?, stale: Boolean = false): BlockState? {
        blocks[T] = state
        if (!stale) if (neighbour == null) blocks -= T + from else blocks[T + from] = neighbour
        return ShapeUpdates.update(this, T, state, from, neighbour)
    }

    private fun update(state: BlockState, from: Directions, neighbour: BlockState?, vararg blocks: Pair<BlockPosition, BlockState?>, stale: Boolean = false, tags: TagManager? = vanilla) = level(*blocks, tags = tags).update(state, from, neighbour, stale)

    private fun assertValues(state: BlockState?, vararg values: Pair<String, String>) {
        for ((key, value) in values) assertEquals(state?.value(key), value, "$key of $state")
    }

    private val vanilla: TagManager by lazy {
        val blocks = mapOf(
            "walls" to listOf("cobblestone_wall", "mossy_cobblestone_wall", "stone_brick_wall", "brick_wall"),
            "fences" to WOODS.map { "${it}_fence" } + "nether_brick_fence",
            "wooden_fences" to WOODS.map { "${it}_fence" },
            "shulker_boxes" to listOf("shulker_box"),
            "wall_post_override" to listOf("torch", "soul_torch", "redstone_torch", "copper_torch", "tripwire"),
            "wall_side_shape_override" to listOf("honey_block"),
            "copper_chests" to COPPER.map { "${it}copper_chest" },
            "jukebox_containers" to listOf("chest", "trapped_chest") + COPPER.map { "${it}copper_chest" },
            "speleothems" to listOf("icicle", "pointed_dripstone", "sulfur_spike"),
            "snow" to listOf("snow", "snow_block", "powder_snow"),
            "soul_fire_base_blocks" to listOf("soul_sand", "soul_soil"),
            "supports_bamboo" to listOf("sand", "dirt", "grass_block", "gravel", "bamboo", "bamboo_sapling"),
            "supports_chorus_plant" to listOf("end_stone"),
            "supports_big_dripleaf" to listOf("clay", "dirt"),
            "supports_pumpkin_stem" to listOf("farmland"),
            "supports_vegetation" to listOf("dirt", "grass_block"),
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
    private val water get() = s("water")
    private fun wire(north: String = "none", east: String = "none", south: String = "none", west: String = "none") = s("redstone_wire", "north" to north, "east" to east, "south" to south, "west" to west)
    private val cross get() = wire("side", "side", "side", "side")

    fun `fences, bars and panes`() {
        assertValues(update(s("oak_fence"), Directions.EAST, stone), "east" to "true")
        assertValues(update(s("oak_fence", "east" to "true"), Directions.EAST, s("nether_brick_fence")), "east" to "false")
        s("oak_fence", "north" to "true").let { assertEquals(update(it, Directions.UP, stone), it) }
        assertValues(update(s("glass_pane"), Directions.WEST, s("iron_bars")), "west" to "true")
        assertValues(update(s("glass_pane", "west" to "true"), Directions.WEST, s("melon")), "west" to "false")
        s("glass_pane").let { assertEquals(update(it, Directions.WEST, s("melon")), it) }
        assertValues(update(s("oak_fence"), Directions.EAST, stone, E to null, stale = true), "east" to "true")
        assertValues(update(s("oak_fence"), Directions.NORTH, s("oak_fence_gate", "facing" to "east")), "north" to "true")
        assertValues(update(s("oak_fence", "north" to "true"), Directions.NORTH, s("oak_fence_gate", "facing" to "north")), "north" to "false")
        assertValues(update(s("glass_pane"), Directions.EAST, s("cobblestone_wall")), "east" to "true")
        assertValues(update(s("glass_pane", "east" to "true"), Directions.EAST, s("cobblestone_wall"), tags = null), "east" to "false")
    }

    fun walls() {
        val pair = s("cobblestone_wall", "north" to "low", "south" to "low", "up" to "false")
        assertValues(update(pair, Directions.UP, stone), "north" to "tall", "south" to "tall", "east" to "none", "west" to "none", "up" to "false")
        assertValues(update(s("cobblestone_wall", "north" to "tall", "south" to "tall", "up" to "false"), Directions.UP, null), "north" to "low", "south" to "low", "up" to "false")
        assertValues(update(s("cobblestone_wall", "north" to "low", "up" to "true"), Directions.EAST, stone), "north" to "low", "east" to "low", "south" to "none", "west" to "none", "up" to "true")
        assertValues(update(pair, Directions.WEST, null, A to s("torch")), "north" to "low", "south" to "low", "east" to "none", "west" to "none", "up" to "true")
        assertEquals(update(pair, Directions.DOWN, null, A to stone), pair)
        assertValues(update(pair, Directions.UP, stone, A to null, stale = true), "north" to "tall", "south" to "tall")
    }

    fun `fence gates`() {
        val gate = s("oak_fence_gate", "facing" to "north")
        assertValues(update(gate, Directions.WEST, s("cobblestone_wall")), "in_wall" to "true")
        assertValues(update(gate.withValue("in_wall", "true"), Directions.WEST, null), "in_wall" to "false")
        assertEquals(update(gate, Directions.NORTH, s("cobblestone_wall")), gate)
        assertValues(update(gate.withValue("in_wall", "true"), Directions.WEST, null, E to s("cobblestone_wall")), "in_wall" to "true")
        assertValues(update(gate.withValue("in_wall", "true"), Directions.WEST, s("cobblestone_wall"), tags = null), "in_wall" to "false")
    }

    fun stairs() {
        val stairs = s("oak_stairs", "facing" to "north", "half" to "bottom")
        val east = s("oak_stairs", "facing" to "east", "half" to "bottom")
        assertValues(update(stairs, Directions.NORTH, east), "shape" to "outer_right")
        assertValues(update(stairs, Directions.SOUTH, east), "shape" to "inner_right")
        assertEquals(update(stairs, Directions.UP, east, N to east), stairs)
        assertValues(update(stairs.withValue("waterlogged", "true"), Directions.EAST, water, N to east), "waterlogged" to "true", "shape" to "outer_right")
        assertValues(update(stairs.withValue("shape", "outer_right"), Directions.NORTH, east, N to null, stale = true), "shape" to "straight")
    }

    fun `tripwire, chorus plant and huge mushrooms`() {
        assertValues(update(s("tripwire"), Directions.EAST, s("tripwire_hook", "facing" to "west")), "east" to "true")
        assertValues(update(s("tripwire", "east" to "true"), Directions.EAST, s("tripwire_hook", "facing" to "north")), "east" to "false")
        s("tripwire").let { assertEquals(update(it, Directions.EAST, s("tripwire_hook", "facing" to "north")), it) }
        assertValues(update(s("tripwire"), Directions.SOUTH, s("tripwire")), "south" to "true")
        s("tripwire").let { assertEquals(update(it, Directions.UP, s("tripwire")), it) }

        val plant = s("chorus_plant", "down" to "true")
        assertValues(update(plant, Directions.UP, s("chorus_flower"), B to s("end_stone")), "up" to "true", "down" to "true")
        assertEquals(update(plant, Directions.UP, s("chorus_flower"), B to s("end_stone"), W to s("chorus_plant"), W + Directions.DOWN to s("end_stone"), A to stone, stale = true), plant)
        assertValues(update(plant, Directions.DOWN, s("end_stone")), "down" to "true")
        assertValues(update(plant, Directions.DOWN, stone, W to s("chorus_plant"), W + Directions.DOWN to s("end_stone")), "down" to "false")

        val mushroom = s("brown_mushroom_block")
        assertValues(update(mushroom, Directions.EAST, mushroom), "east" to "false", "west" to "true")
        mushroom.withValue("east", "false").let { assertEquals(update(it, Directions.EAST, null), it) }
        assertEquals(update(mushroom, Directions.EAST, s("red_mushroom_block")), mushroom)
    }

    fun `pale moss carpet`() {
        val bottom = s("pale_moss_carpet", "bottom" to "true")
        assertValues(update(bottom, Directions.EAST, stone), "east" to "low", "north" to "none")
        val top = s("pale_moss_carpet", "bottom" to "false", "east" to "low")
        assertValues(update(bottom, Directions.UP, top, E to stone), "east" to "tall")
        val upper = s("pale_moss_carpet", "bottom" to "false", "north" to "low", "east" to "low")
        val lower = s("pale_moss_carpet", "bottom" to "true", "east" to "low")
        assertValues(update(upper, Directions.DOWN, lower, E to stone, N to stone), "north" to "none", "east" to "low")
        assertNull(update(upper, Directions.EAST, null, B to lower, N to stone))
        assertNull(update(upper, Directions.DOWN, stone))
        assertNull(update(bottom, Directions.DOWN, null))
        assertValues(update(s("pale_moss_carpet", "bottom" to "false", "east" to "tall"), Directions.NORTH, null, B to lower, E to stone), "east" to "tall")
        val north = s("pale_moss_carpet", "bottom" to "true", "north" to "low")
        assertValues(update(upper, Directions.UP, top, B to north, E to stone, N to stone), "north" to "low", "east" to "none")
    }

    fun `redstone wire`() {
        assertEquals(update(cross, Directions.EAST, wire()), wire(east = "side", west = "side"))
        assertEquals(update(wire(east = "side", west = "side"), Directions.EAST, null), cross)
        assertEquals(update(wire(), Directions.UP, stone), wire())
        assertEquals(update(wire(east = "side", west = "side"), Directions.EAST, stone, E + Directions.UP to wire()), wire(east = "up", west = "side"))
        assertEquals(update(wire(east = "side", west = "side"), Directions.UP, stone), cross)
        assertEquals(update(wire(), Directions.UP, null, E to wire()), wire(east = "side", west = "side"))
        assertEquals(update(wire(north = "side", south = "side"), Directions.EAST, wire()), wire(east = "side", west = "side"))
        assertEquals(update(wire(north = "side", south = "side", east = "side"), Directions.EAST, s("repeater", "facing" to "west"), N to wire()), wire(north = "side", south = "side", east = "side"))
        val powered = cross.withValue("power", "7")
        assertEquals(update(powered, Directions.EAST, wire()), wire(east = "side", west = "side").withValue("power", "7"))
        assertNull(update(cross, Directions.DOWN, null))
        assertNull(update(cross, Directions.DOWN, s("oak_fence")))
        assertEquals(update(cross, Directions.DOWN, s("hopper")), cross)
        assertEquals(update(cross, Directions.DOWN, stone, B to null, stale = true), cross)
    }

    fun `chests and copper chests`() {
        val single = s("chest", "facing" to "north")
        assertValues(update(single, Directions.EAST, single.withValue("type", "right")), "type" to "left")
        assertValues(update(single.withValue("type", "left"), Directions.EAST, null), "type" to "single")
        single.withValue("type", "left").let { assertEquals(update(it, Directions.EAST, s("chest", "facing" to "south")), it) }
        single.withValue("type", "left").let { assertEquals(update(it, Directions.WEST, null), it) }
        assertEquals(update(single, Directions.EAST, s("trapped_chest", "facing" to "north", "type" to "right")), single)
        assertEquals(update(single, Directions.UP, single.withValue("type", "right")), single)
        assertEquals(update(single, Directions.EAST, single.withValue("type", "left")), single)

        val waxed = s("waxed_copper_chest", "facing" to "north", "waterlogged" to "true")
        val partner = s("copper_chest", "facing" to "north", "type" to "right")
        assertEquals(update(waxed, Directions.EAST, partner), s("copper_chest", "facing" to "north", "type" to "left", "waterlogged" to "true"))
        assertEquals(update(s("copper_chest", "facing" to "north", "type" to "left"), Directions.EAST, s("waxed_exposed_copper_chest", "facing" to "north", "type" to "right")), s("waxed_exposed_copper_chest", "facing" to "north", "type" to "left"))
        assertEquals(update(waxed, Directions.EAST, partner, tags = null), waxed)
    }

    fun `doors, beds, big dripleaf and attached stems`() {
        val iron = s("iron_door", "half" to "upper", "facing" to "west", "open" to "true")
        assertEquals(update(s("oak_door", "half" to "lower"), Directions.UP, iron), iron.withValue("half", "lower"))
        assertNull(update(s("oak_door", "half" to "lower"), Directions.UP, null))
        assertNull(update(s("oak_door", "half" to "lower"), Directions.DOWN, null))

        val foot = s("red_bed", "facing" to "south", "part" to "foot")
        assertValues(update(foot, Directions.SOUTH, s("red_bed", "facing" to "south", "part" to "head", "occupied" to "true")), "occupied" to "true", "part" to "foot")
        assertNull(update(foot, Directions.SOUTH, null))
        assertNull(update(foot, Directions.SOUTH, s("blue_bed", "facing" to "south", "part" to "head")))
        assertEquals(update(foot, Directions.NORTH, null), foot)
        assertNull(update(foot.withValue("part", "head"), Directions.NORTH, null))

        val leaf = s("big_dripleaf", "facing" to "east")
        assertEquals(update(leaf, Directions.UP, leaf, B to s("clay")), s("big_dripleaf_stem", "facing" to "east", "waterlogged" to "false"))
        assertEquals(update(leaf.withValue("waterlogged", "true"), Directions.UP, leaf, B to s("clay")), s("big_dripleaf_stem", "facing" to "east", "waterlogged" to "true"))
        assertNull(update(leaf, Directions.DOWN, stone))
        assertEquals(update(leaf, Directions.UP, null, B to s("clay")), leaf)

        val attached = s("attached_pumpkin_stem", "facing" to "east")
        assertEquals(update(attached, Directions.EAST, null), s("pumpkin_stem", "age" to "7"))
        assertEquals(update(attached, Directions.EAST, s("pumpkin"), B to s("farmland")), attached)
        assertEquals(update(attached, Directions.WEST, null, B to s("farmland")), attached)
        assertNull(update(attached, Directions.WEST, null))
    }

    fun `neighbour-derived values`() {
        assertValues(update(s("grass_block"), Directions.UP, s("snow")), "snowy" to "true")
        assertValues(update(s("grass_block", "snowy" to "true"), Directions.UP, null), "snowy" to "false")
        s("grass_block", "snowy" to "true").let { assertEquals(update(it, Directions.EAST, null), it) }
        assertValues(update(s("grass_block"), Directions.UP, s("snow"), tags = null), "snowy" to "false")

        assertValues(update(s("note_block"), Directions.UP, s("zombie_head")), "instrument" to "zombie")
        assertValues(update(s("note_block", "instrument" to "zombie"), Directions.DOWN, s("zombie_head")), "instrument" to "harp")
        s("note_block").let { assertEquals(update(it, Directions.NORTH, s("zombie_head"), A to s("zombie_head")), it) }
        assertValues(update(s("note_block"), Directions.DOWN, s("gold_block")), "instrument" to "bell")
        assertValues(update(s("note_block"), Directions.UP, s("zombie_wall_head"), B to s("white_wool")), "instrument" to "guitar")
        assertValues(update(s("note_block", "instrument" to "bell"), Directions.UP, s("piglin_head"), B to s("gold_block")), "instrument" to "piglin")

        val chest = s("chest", "facing" to "north")
        assertValues(level().also { it.containers += A }.update(s("jukebox"), Directions.UP, chest), "playlist_mode" to "true")
        assertValues(level().also { it.containers += A }.update(s("jukebox", "playlist_mode" to "true"), Directions.UP, chest.withValue("type", "left")), "playlist_mode" to "false")
        assertValues(level(A to chest).also { it.containers += A }.update(s("jukebox"), Directions.WEST, null), "playlist_mode" to "true")
        assertValues(update(s("jukebox", "playlist_mode" to "true"), Directions.UP, chest), "playlist_mode" to "false")

        assertValues(update(s("campfire"), Directions.DOWN, s("hay_block")), "signal_fire" to "true")
        assertValues(update(s("campfire", "signal_fire" to "true"), Directions.DOWN, stone), "signal_fire" to "false")
        s("campfire").let { assertEquals(update(it, Directions.UP, s("hay_block"), B to s("hay_block")), it) }

        assertValues(update(s("pale_hanging_moss", "tip" to "false"), Directions.DOWN, null, A to stone), "tip" to "true")
        assertValues(update(s("pale_hanging_moss", "tip" to "true"), Directions.EAST, null, A to stone, B to s("pale_hanging_moss")), "tip" to "false")
    }

    fun fire() {
        val planks = s("oak_planks")
        val fire = s("fire", "age" to "5", "west" to "true", "north" to "true")
        assertEquals(update(fire, Directions.NORTH, null, B to null, W to planks), s("fire", "age" to "5", "west" to "true"))
        assertNull(update(s("fire", "age" to "5", "west" to "true"), Directions.WEST, null, B to null))
        assertEquals(update(s("fire", "age" to "3"), Directions.DOWN, s("soul_soil")), s("soul_fire"))
        assertEquals(update(s("fire", "age" to "3", "east" to "true"), Directions.EAST, null, B to planks), s("fire", "age" to "3"))
        assertEquals(update(s("fire", "age" to "3"), Directions.DOWN, s("soul_soil"), tags = null), s("fire", "age" to "3"))
        assertEquals(update(s("soul_fire"), Directions.EAST, null, B to s("soul_soil")), s("soul_fire"))
        assertNull(update(s("soul_fire"), Directions.DOWN, stone))
    }

    fun speleothems() {
        val tip = s("pointed_dripstone", "vertical_direction" to "up", "thickness" to "tip")
        assertValues(update(tip, Directions.UP, tip), "thickness" to "frustum")
        assertValues(update(tip, Directions.UP, s("pointed_dripstone", "vertical_direction" to "down", "thickness" to "tip_merge")), "thickness" to "tip_merge")
        assertValues(update(tip, Directions.UP, s("pointed_dripstone", "vertical_direction" to "down", "thickness" to "tip")), "thickness" to "tip")
        assertValues(update(tip.withValue("thickness", "tip_merge"), Directions.UP, s("pointed_dripstone", "vertical_direction" to "down", "thickness" to "tip")), "thickness" to "tip_merge")
        assertEquals(update(tip.withValue("thickness", "frustum"), Directions.DOWN, null), tip.withValue("thickness", "frustum"))
        assertEquals(update(tip.withValue("thickness", "frustum"), Directions.EAST, null), tip.withValue("thickness", "frustum"))
        assertValues(update(tip.withValue("thickness", "frustum"), Directions.UP, null), "thickness" to "tip")
        assertValues(update(tip.withValue("thickness", "frustum"), Directions.UP, tip.withValue("thickness", "frustum"), B to tip), "thickness" to "middle")
    }

    fun `growing plants and bamboo`() {
        val kelp = level()
        assertEquals(kelp.update(s("kelp", "age" to "7"), Directions.UP, s("kelp")), s("kelp_plant"))
        assertEquals(kelp.draws, emptyList<Int>())
        assertEquals(kelp.update(s("kelp_plant"), Directions.UP, water), s("kelp", "age" to "13"))
        assertEquals(kelp.draws, listOf(25))
        assertEquals(kelp.update(s("kelp_plant"), Directions.UP, s("kelp")), s("kelp_plant"))
        assertEquals(kelp.update(s("kelp_plant"), Directions.DOWN, null), s("kelp_plant"))
        assertEquals(kelp.draws, listOf(25))

        val vines = level(A to stone)
        assertEquals(vines.update(s("cave_vines_plant", "berries" to "true"), Directions.DOWN, null), s("cave_vines", "berries" to "true", "age" to "13"))
        assertEquals(vines.draws, listOf(25))
        assertEquals(vines.update(s("cave_vines", "berries" to "true"), Directions.DOWN, s("cave_vines")), s("cave_vines_plant", "berries" to "true"))
        assertEquals(level(A to stone, B to s("cave_vines")).update(s("cave_vines"), Directions.UP, stone), s("cave_vines_plant"))
        assertEquals(level(B to s("cave_vines")).update(s("cave_vines"), Directions.UP, null), s("cave_vines"))
        assertEquals(level(A to s("twisting_vines")).update(s("twisting_vines"), Directions.DOWN, stone), s("twisting_vines_plant"))

        val sand = B to s("sand")
        assertValues(update(s("bamboo", "age" to "0"), Directions.UP, s("bamboo", "age" to "1"), sand), "age" to "1")
        s("bamboo", "age" to "1").let { assertEquals(update(it, Directions.UP, it, sand), it) }
        s("bamboo", "age" to "0").let { assertEquals(update(it, Directions.DOWN, null), it) }
        assertEquals(update(s("bamboo_sapling"), Directions.UP, s("bamboo", "age" to "0"), sand), s("bamboo", "age" to "0", "leaves" to "none", "stage" to "0"))
        assertEquals(update(s("bamboo_sapling"), Directions.EAST, s("bamboo"), sand), s("bamboo_sapling"))
        assertNull(update(s("bamboo_sapling"), Directions.EAST, null))
    }

    fun bell() {
        val double = s("bell", "attachment" to "double_wall", "facing" to "east")
        assertValues(update(double, Directions.EAST, null, W to stone), "attachment" to "single_wall", "facing" to "west")
        assertValues(update(double, Directions.WEST, null, E to stone), "attachment" to "single_wall", "facing" to "east")
        assertValues(update(s("bell", "attachment" to "single_wall", "facing" to "east"), Directions.WEST, stone, E to stone), "attachment" to "double_wall", "facing" to "east")
        assertEquals(update(double, Directions.EAST, s("oak_stairs", "facing" to "east", "half" to "bottom"), W to stone), double)
        assertValues(update(double, Directions.EAST, s("oak_stairs", "facing" to "west", "half" to "bottom"), W to stone), "attachment" to "single_wall", "facing" to "west")
        s("bell", "attachment" to "floor", "facing" to "east").let { assertEquals(update(it, Directions.EAST, null), it) }
        assertNull(update(s("bell", "attachment" to "floor", "facing" to "east"), Directions.DOWN, null))
        assertNull(update(s("bell", "attachment" to "single_wall", "facing" to "east"), Directions.EAST, null))
        s("bell", "attachment" to "single_wall", "facing" to "east").let { assertEquals(update(it, Directions.NORTH, stone, E to stone), it) }
    }

    fun `concrete powder and potent sulfur`() {
        assertEquals(update(s("white_concrete_powder"), Directions.NORTH, water), s("white_concrete"))
        s("white_concrete_powder").let { assertEquals(update(it, Directions.DOWN, water), it) }
        assertEquals(update(s("white_concrete_powder"), Directions.EAST, null, A to s("oak_slab", "type" to "top", "waterlogged" to "true")), s("white_concrete"))
        s("white_concrete_powder").let { assertEquals(update(it, Directions.EAST, null, A to s("oak_slab", "type" to "bottom", "waterlogged" to "true")), it) }
        s("white_concrete_powder").let { assertEquals(update(it, Directions.NORTH, water, tags = null), it) }

        val magma = level(B to s("magma_block"))
        assertValues(magma.update(s("potent_sulfur", "potent_sulfur_state" to "dry"), Directions.UP, water), "potent_sulfur_state" to "dormant")
        assertValues(magma.update(s("potent_sulfur", "potent_sulfur_state" to "erupting"), Directions.EAST, null), "potent_sulfur_state" to "erupting")
        assertValues(magma.update(s("potent_sulfur", "potent_sulfur_state" to "dormant"), Directions.EAST, null), "potent_sulfur_state" to "dormant")
        assertValues(magma.update(s("potent_sulfur", "potent_sulfur_state" to "wet"), Directions.EAST, null), "potent_sulfur_state" to "dormant")
        assertValues(magma.update(s("potent_sulfur", "potent_sulfur_state" to "erupting"), Directions.UP, null), "potent_sulfur_state" to "dry")
        assertValues(update(s("potent_sulfur", "potent_sulfur_state" to "erupting"), Directions.EAST, null, A to water), "potent_sulfur_state" to "wet")
    }

    fun `potent sulfur countdown`() {
        fun countdown(from: String, place: Boolean = false): Pair<String?, Int> {
            val world = modern().session.world
            world[B] = s("magma_block")
            world[A] = water
            world[T] = s("potent_sulfur", "potent_sulfur_state" to from)
            val entity = world.getBlockEntity(T) as PotentSulfurBlockEntity
            entity.countdown = 37
            entity.eruptionStart = 5L
            val state = if (place) BlockPlacement.state(BlockPlacement.WorldLevel(world), BlockPlacement.Context(T, Directions.UP, Vec3d(0.5, 64.5, 0.5), false, world[T]!!.block, null, 0.0f, 0.0f, false, replacing = true), world[T]!!.block.states.default)
            else ShapeUpdates.update(ShapeUpdates.WorldLevel(world), T, world[T]!!, Directions.EAST, null)
            assertEquals(entity.eruptionStart, 5L)
            return state?.value("potent_sulfur_state") to entity.countdown
        }
        assertEquals(countdown("wet"), "dormant" to -1)
        assertEquals(countdown("dry"), "dormant" to -1)
        assertEquals(countdown("continuous"), "dormant" to -1)
        assertEquals(countdown("dormant"), "dormant" to 37)
        assertEquals(countdown("erupting"), "erupting" to 37)
        assertEquals(countdown("erupting", place = true), "dormant" to -1)
        val missing = modern().session.world
        missing[B] = s("magma_block")
        missing[A] = water
        ShapeUpdates.update(ShapeUpdates.WorldLevel(missing), T, s("potent_sulfur", "potent_sulfur_state" to "wet"), Directions.EAST, null)
        assertNull(missing.getBlockEntityOrNull(T))
    }

    fun `multiface blocks and vine`() {
        assertEquals(update(s("glow_lichen", "down" to "true", "north" to "true"), Directions.NORTH, null), s("glow_lichen", "down" to "true"))
        s("glow_lichen", "down" to "true", "north" to "true").let { assertEquals(update(it, Directions.DOWN, stone, N to stone), it) }
        assertNull(update(s("glow_lichen", "north" to "true"), Directions.NORTH, null))
        val vine = s("vine", "north" to "true", "east" to "true")
        assertEquals(update(vine, Directions.EAST, null, N to stone), s("vine", "north" to "true"))
        assertEquals(update(vine, Directions.DOWN, null), vine)
        assertNull(update(s("vine", "north" to "true"), Directions.NORTH, null))
    }

    fun `families that never change`() {
        s("oak_leaves", "distance" to "3").let { assertEquals(update(it, Directions.EAST, s("oak_log")), it) }
        s("scaffolding", "distance" to "2").let { for (direction in Directions.VALUES) assertEquals(update(it, direction, null, B to null), it) }
        s("repeater", "facing" to "north").let { assertEquals(update(it, Directions.EAST, s("repeater", "facing" to "west", "powered" to "true")), it) }
        s("rail", "shape" to "north_south").let { assertEquals(update(it, Directions.EAST, s("rail")), it) }
        s("candle").let { assertEquals(update(it, Directions.DOWN, null), it) }
        assertNull(update(s("torch"), Directions.DOWN, null))
        s("torch").let { assertEquals(update(it, Directions.EAST, null, B to null), it) }
        assertNull(update(s("white_carpet"), Directions.EAST, null, B to null))
        assertNull(update(s("wall_torch", "facing" to "north"), Directions.SOUTH, null))
        s("wall_torch", "facing" to "north").let { assertEquals(update(it, Directions.NORTH, null), it) }
        assertNull(update(s("repeater"), Directions.DOWN, s("oak_fence")))
        s("water").let { assertEquals(update(it, Directions.EAST, null), it) }
        s("observer", "facing" to "east").let { assertEquals(update(it, Directions.EAST, stone), it) }
        s("oak_slab", "waterlogged" to "true").let { assertEquals(update(it, Directions.EAST, null), it) }
        s("piston", "extended" to "true", "facing" to "up").let { assertEquals(update(it, Directions.UP, null), it) }
        assertNull(update(s("piston_head", "facing" to "up"), Directions.DOWN, null))
    }

    fun `corals and beehives draw`() {
        val dry = level()
        s("tube_coral", "waterlogged" to "false").let { assertEquals(dry.update(it, Directions.EAST, null), it) }
        assertEquals(dry.draws, listOf(40))
        s("tube_coral", "waterlogged" to "true").let { assertEquals(dry.update(it, Directions.EAST, null), it) }
        assertEquals(dry.draws, listOf(40))
        s("tube_coral_block").let { assertEquals(dry.update(it, Directions.UP, null), it) }
        assertEquals(dry.draws, listOf(40, 40))
        assertNull(dry.update(s("tube_coral", "waterlogged" to "false"), Directions.DOWN, null))
        s("dead_tube_coral", "waterlogged" to "false").let { assertEquals(level().update(it, Directions.EAST, null), it) }
        s("dead_tube_coral_block").let { assertEquals(dry.update(it, Directions.UP, null), it) }
        assertEquals(dry.draws, listOf(40, 40))
        val wet = level(N to water)
        wet.update(s("tube_coral", "waterlogged" to "false"), Directions.EAST, null)
        wet.update(s("tube_coral_block"), Directions.EAST, null)
        wet.update(s("tube_coral_wall_fan", "waterlogged" to "false", "facing" to "north"), Directions.EAST, null)
        assertEquals(wet.draws, emptyList<Int>())

        val hive = level().also { it.bees = 1 }
        s("beehive").let { assertEquals(hive.update(it, Directions.EAST, s("fire")), it) }
        assertEquals(hive.floats, 1)
        hive.update(s("beehive"), Directions.EAST, s("soul_fire"))
        hive.update(s("bee_nest"), Directions.WEST, null)
        assertEquals(hive.floats, 1)
    }

    private fun BlockState.withValue(name: String, value: String): BlockState {
        val property = properties.keys.first { it.name == name }
        return withProperties(property to (block.states as PropertyStateManager).value(property, value)!!)
    }

    private fun modern(): LocalPlayerEntity = InteractionSpecUtil.create().apply {
        session.registries.parent = registries
        session.tags = vanilla
        forceTeleport(Vec3d(8.5, 70.0, 8.5))
        session.world.neighborShapeUpdater = ShapeUpdates.UPDATER
    }

    private data class Request(val target: BlockPosition, val from: Directions, val changed: BlockPosition, val state: BlockState?)

    private fun World.record(): MutableList<Request> {
        val requests = ArrayList<Request>()
        neighborShapeUpdater = { world, target, from, changed, state, depth ->
            requests += Request(target, from, changed, state)
            ShapeUpdates.UPDATER(world, target, from, changed, state, depth)
        }
        return requests
    }

    fun `direction order and depth-first nesting`() {
        val world = modern().session.world
        world[W] = s("oak_fence")
        world[E] = s("oak_fence")
        val requests = world.record()
        world.predictions.predict { world[T] = stone }
        val west = ShapeUpdates.ORDER.map { Request(W + it, it.inverted, W, s("oak_fence", "east" to "true")) }
        val east = ShapeUpdates.ORDER.map { Request(E + it, it.inverted, E, s("oak_fence", "west" to "true")) }
        val direct = ShapeUpdates.ORDER.map { Request(T + it, it.inverted, T, stone) }
        assertEquals(ShapeUpdates.ORDER.toList(), listOf(Directions.WEST, Directions.EAST, Directions.NORTH, Directions.SOUTH, Directions.DOWN, Directions.UP))
        assertEquals(requests, direct.take(1) + west + direct.subList(1, 2) + east + direct.drop(2))
        assertEquals(world[W], s("oak_fence", "east" to "true"))
        assertEquals(world[E], s("oak_fence", "west" to "true"))
        assertTrue(world.predictions[W] != null && world.predictions[E] != null)
    }

    fun `air results and known-shape writes`() {
        val world = modern().session.world
        world[B] = stone
        world[T] = s("torch")
        world[E] = s("oak_fence", "west" to "true")
        world.predictions.predict { world[B] = null }
        assertEquals(world[T], s("torch"))
        world.applyServerBlockChange(T, stone)
        assertEquals(world[E], s("oak_fence", "west" to "true"))
        world.applyServerBlockChange(T, null)
        assertEquals(world[E], s("oak_fence", "west" to "true"))
        world.predictions.predict { world[T] = stone }
        val requests = world.record()
        world.predictions.predict { world[T] = stone }
        world.predictions.predict { world[BlockPosition(1000, 64, 0)] = stone }
        world.predictions.predict { world[BlockPosition(3, 200, 3)] = null }
        assertEquals(requests, emptyList<Request>())
        world.predictions.predict { world[T] = null }
        assertEquals(world[E], s("oak_fence"))
    }

    fun `emptying a section disconnects a fence across the chunk boundary`() {
        for (air in listOf(null, s("cave_air"))) {
            val world = modern().session.world
            world[W] = s("oak_fence")
            world.predictions.predict { world[T] = stone }
            assertEquals(world[W], s("oak_fence", "east" to "true"), "$air")
            world.predictions.predict { world[T] = air }
            assertTrue(world[T.chunkPosition]!![T.sectionHeight]!!.blocks.isEmpty, "$air")
            assertNull(world[T], "$air")
            assertEquals(world[W], s("oak_fence"), "$air")
        }
    }

    fun `wire indirect updates`() {
        val lower = BlockPosition(1, 63, 0)
        fun world() = modern().session.world.also {
            it[B] = stone
            it[lower + Directions.DOWN] = stone
        }

        val broken = world()
        broken[T] = wire(east = "side", west = "side")
        broken[lower] = wire(west = "up", east = "side")
        var requests = broken.record()
        broken.predictions.predict { broken[T] = null }
        assertEquals(requests.first(), Request(lower, Directions.WEST, B, stone))
        assertEquals(requests.count { it.target == lower }, 1)
        assertEquals(requests.indexOf(Request(E, Directions.WEST, T, null)), 8)
        assertEquals(broken[lower], cross)

        val placed = world()
        placed[lower] = cross
        requests = placed.record()
        placed.predictions.predict { placed[T] = wire(east = "side", west = "side") }
        assertEquals(requests.subList(0, 6), ShapeUpdates.ORDER.map { Request(T + it, it.inverted, T, wire(east = "side", west = "side")) })
        assertEquals(requests[6], Request(lower, Directions.WEST, B, stone))
        assertEquals(requests.count { it.target == lower }, 1)
        assertEquals(placed[lower], wire(west = "up", east = "side"))

        val blocked = world()
        blocked[T] = wire(east = "side", west = "side")
        blocked[E] = wire(west = "side", east = "side")
        blocked[lower] = cross
        requests = blocked.record()
        blocked.predictions.predict { blocked[T] = null }
        assertFalse(requests.any { it.target == lower && it.from == Directions.WEST })
        assertEquals(requests.first(), Request(W, Directions.EAST, T, null))
        assertEquals(blocked[lower], cross)

        val above = world()
        val upper = BlockPosition(1, 65, 0)
        above[E] = stone
        above[T] = wire(east = "up", west = "side")
        above[upper] = wire(west = "side", east = "side")
        requests = above.record()
        above.predictions.predict { above[T] = null }
        assertEquals(requests.first(), Request(upper, Directions.WEST, A, null))
        assertEquals(above[upper], cross)
    }

    fun `chain cap`() {
        val world = modern().session.world
        var count = 0
        world.neighborShapeUpdater = { level, target, _, _, _, depth ->
            if (++count <= ShapeUpdates.CHAIN_LIMIT) level.setBlock(target, if (level[target] == null) stone else null, playerCaused = false, updateNeighbors = true, neighborDepth = depth)
        }
        world.setBlock(BlockPosition(8, 64, 8), stone, playerCaused = false, updateNeighbors = true)
        assertEquals(count, ShapeUpdates.CHAIN_LIMIT + 5)
    }

    fun `draw order of dry corals`() {
        val world = modern().session.world
        val draws = ArrayList<Int>()
        world::random.forceSet(object : Random() {
            override fun nextInt(bound: Int): Int {
                draws += bound
                return 0
            }
        })
        world[B] = stone
        world[W + Directions.DOWN] = stone
        world[W] = s("tube_coral", "waterlogged" to "false")
        world[E] = s("tube_coral_block")
        world[A] = s("dead_tube_coral_block")
        world.predictions.predict { world[T] = stone }
        assertEquals(draws, listOf(40, 40))
    }

    fun `beehive bees are offered to a fire`() {
        val world = modern().session.world
        var floats = 0
        world::random.forceSet(object : Random() {
            override fun nextFloat(): Float {
                floats++
                return 0.5f
            }
        })
        world[T] = s("beehive")
        val hive = world.getBlockEntity(T) as BeehiveBlockEntity
        hive.bees += BeehiveBlockEntity.Bee(mapOf("flower_pos" to intArrayOf(1, 2, 3)), 0, 0)
        hive.bees += BeehiveBlockEntity.Bee(emptyMap(), 0, 0)
        hive.bees += BeehiveBlockEntity.Bee(null, 0, 0)
        world.predictions.predict { world[E] = s("fire") }
        assertEquals(floats, 0)
        hive.flowerPosition = intArrayOf(4, 5, 6)
        world.predictions.predict { world[W] = s("fire") }
        assertEquals(floats, 2)
        assertEquals(hive.bees.size, 3)
        assertEquals(world[T], s("beehive"))
    }

    fun `moving piston finish`() {
        val world = modern().session.world
        fun moving(moved: BlockState, source: Boolean = false): PistonBlockEntity {
            world[T] = s("moving_piston", "facing" to "east")
            return world.createMovingPiston(T)!!.apply { setMovement(moved, Directions.EAST, extending = true, source = source, progress = 1.0f) }
        }

        world[E] = stone
        world[W] = s("oak_fence")
        var entity = moving(s("oak_fence"))
        repeat(5) { entity.tick() }
        assertEquals(world[T], s("moving_piston", "facing" to "east"))
        entity.tick()
        assertEquals(world[T], s("oak_fence", "east" to "true", "west" to "true"))
        assertEquals(world[W], s("oak_fence", "east" to "true"))
        assertNull(world.getBlockEntityOrNull(T))

        entity = moving(s("white_carpet"))
        repeat(6) { entity.tick() }
        assertEquals(world[T], s("white_carpet"))
        assertEquals(world[W], s("oak_fence", "east" to "true"))

        world[W] = s("piston", "facing" to "east", "extended" to "true")
        entity = moving(s("piston_head", "facing" to "east"), source = true)
        repeat(6) { entity.tick() }
        assertEquals(world[T], s("piston_head", "facing" to "east"))

        world[W] = s("oak_fence")
        moving(s("oak_fence")).finishNow()
        assertEquals(world[T], s("oak_fence", "east" to "true", "west" to "true"))
        assertEquals(world[W], s("oak_fence", "east" to "true"))
        moving(s("oak_fence"), source = true).finishNow()
        assertNull(world[T])
        assertEquals(world[W], s("oak_fence"))
    }

    fun `piston block events`() {
        val world = modern().session.world
        val extending = BlockPosition(4, 64, 4)
        world[extending] = s("piston", "facing" to "east")
        world[extending + Directions.EAST] = stone
        world[extending + Directions.EAST + Directions.SOUTH] = s("oak_fence", "north" to "true")
        BlockEvents.handle(world.session, extending, 0, 5)
        assertEquals(world[extending], s("piston", "facing" to "east", "extended" to "true"))
        assertEquals(world[extending + Directions.EAST + Directions.SOUTH], s("oak_fence"))

        val dropping = BlockPosition(4, 64, 8)
        world[dropping] = s("piston", "facing" to "east", "extended" to "true")
        world[dropping + Directions.EAST] = stone
        world[dropping + Directions.EAST + Directions.SOUTH] = s("oak_fence", "north" to "true")
        BlockEvents.handle(world.session, dropping, 1, 5)
        assertNull(world[dropping + Directions.EAST])
        assertEquals(world[dropping + Directions.EAST + Directions.SOUTH], s("oak_fence"))
    }

    private companion object {
        val T = BlockPosition(0, 64, 0)
        val B = BlockPosition(0, 63, 0)
        val A = BlockPosition(0, 65, 0)
        val N = BlockPosition(0, 64, -1)
        val E = BlockPosition(1, 64, 0)
        val W = BlockPosition(-1, 64, 0)
        val WOODS = listOf("oak", "spruce", "birch", "acacia", "cherry", "jungle", "dark_oak", "pale_oak", "crimson", "warped", "mangrove", "bamboo")
        val COPPER = listOf("", "exposed_", "weathered_", "oxidized_", "waxed_", "waxed_exposed_", "waxed_weathered_", "waxed_oxidized_")
    }
}
