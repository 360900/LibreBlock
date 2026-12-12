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

package org.libreblock.data.builtin

import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.registries.identified.Namespaces.minecraft
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Table and test vectors of spec `data/block-states`. */
class BlockStatesTest {
    companion object {
        @JvmStatic
        @BeforeAll
        fun assets() {
            if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        }

        private val COPPER = listOf("", "exposed_", "weathered_", "oxidized_", "waxed_", "waxed_exposed_", "waxed_weathered_", "waxed_oxidized_")
    }

    private val table = BlockStateTable

    private fun block(name: String) = table[minecraft(name)]!!

    private fun values(text: String) = if (text.isEmpty()) emptyMap() else text.split(",").associate { it.substringBefore("=") to it.substringAfter("=") }

    private fun state(name: String, values: String) = block(name).state(values(values))

    private fun index(name: String, property: String, value: String) = block(name).schema.properties.first { it.name == property }.index(value)

    /** Every block of a copper collection: [first] with each weathering and waxing prefix, in registry order. */
    private fun collection(first: String, reg: Int, base: Int, count: Int, default: Int) {
        for ((index, prefix) in COPPER.withIndex()) {
            val name = if (first == "copper_block" && prefix.isNotEmpty() && prefix != "waxed_") "${prefix}copper" else "$prefix$first"
            val block = block(name)
            assertEquals(Triple(reg + index, base + index * count, base + index * count + default), Triple(block.id, block.base, block.default), name)
            assertEquals(count, block.count, name)
        }
    }

    @Test
    fun counts() {
        assertEquals(1311, table.blocks.size)
        assertEquals(BlockStateTable.BLOCKS, table.blocks.size)
        assertEquals(37840, table.states)
        assertEquals(BlockStateTable.STATES, table.states)
        assertEquals(16, Int.SIZE_BITS - (table.states - 1).countLeadingZeroBits())
        assertEquals(123, table.schemas.size)
        assertEquals(table.states, table.blocks.sumOf { it.count })
        for ((id, block) in table.blocks.withIndex()) {
            assertEquals(id, block.id)
            assertEquals(if (id == 0) 0 else table.blocks[id - 1].let { it.base + it.count }, block.base, block.identifier.toString())
            assertEquals(block, table[block.identifier])
        }
    }

    @Test
    fun `boundary states`() {
        val air = block("air")
        assertEquals(listOf(0, 0, 0), listOf(air.id, air.base, air.default))
        val bush = table[1310]!!
        assertEquals(minecraft("firefly_bush"), bush.identifier)
        assertEquals(listOf(37839, 37839), listOf(bush.base, bush.default))
        assertEquals(bush, table.block(37839))
        assertEquals(air, table.block(0))
    }

    @Test
    fun `out of range state ids are no block`() {
        assertNull(table.block(-1))
        assertNull(table.block(37840))
        assertNull(table.values(37840))
        assertNull(table[1311])
        assertNull(table[minecraft("unknown")])
    }

    @Test
    fun `value orders`() {
        assertEquals(listOf("true", "false"), block("furnace").schema.properties.first { it.name == "lit" }.values)
        assertEquals(4, index("snow", "layers", "5"))
        assertEquals(listOf("1", "2", "3", "4", "5", "6", "7", "8"), block("snow").schema.properties.single().values)
        assertEquals(3, index("oak_stairs", "facing", "east"))
        assertEquals(1, index("dispenser", "facing", "east"))
        assertEquals(4, index("hopper", "facing", "east"))
        assertEquals(listOf("north_south", "east_west", "ascending_east", "ascending_west", "ascending_north", "ascending_south"), block("powered_rail").schema.properties.first { it.name == "shape" }.values)
        assertEquals(listOf("x", "z"), block("nether_portal").schema.properties.single().values)
        assertEquals(listOf("up", "down"), block("pointed_dripstone").schema.properties.first { it.name == "vertical_direction" }.values)
        assertEquals(18, index("note_block", "instrument", "trumpet_oxidized"))
        assertEquals(19, index("note_block", "instrument", "trumpet_weathered"))
    }

    @Test
    fun `fence properties are sorted by name`() {
        val schema = block("oak_fence").schema
        assertEquals(listOf("east", "north", "south", "waterlogged", "west"), schema.properties.map { it.name })
        assertEquals(listOf(16, 8, 4, 2, 1), schema.properties.indices.map { schema.stride(it) })
        assertEquals(listOf("down", "east", "north", "south", "up", "waterlogged", "west"), block("glow_lichen").schema.properties.map { it.name })
        assertEquals(listOf("face", "facing", "powered"), block("lever").schema.properties.map { it.name })
        assertEquals(listOf("east", "north", "power", "south", "west"), block("redstone_wire").schema.properties.map { it.name })
    }

    @Test
    fun `decode redstone wire`() {
        val block = table.block(6141)!!
        assertEquals(minecraft("redstone_wire"), block.identifier)
        assertEquals(listOf(5567, 6863), listOf(block.base, block.base + block.count))
        assertEquals(574, 6141 - block.base)
        assertEquals(values("east=side,north=up,power=15,south=none,west=side"), table.values(6141))
    }

    @Test
    fun `redstone wire`() {
        val wire = block("redstone_wire")
        assertEquals(listOf(246, 1296, 5567), listOf(wire.id, wire.count, wire.base))
        assertEquals(5567, state("redstone_wire", "east=up,north=up,power=0,south=up,west=up"))
        assertEquals(6727, state("redstone_wire", "east=none,north=none,power=0,south=none,west=none"))
        assertEquals(6727, wire.default)
        assertEquals(6141, state("redstone_wire", "east=side,north=up,power=15,south=none,west=side"))
        assertEquals(6862, state("redstone_wire", "east=none,north=none,power=15,south=none,west=none"))
    }

    @Test
    fun `note block`() {
        val note = block("note_block")
        assertEquals(listOf(118, 1350, 680), listOf(note.id, note.count, note.base))
        assertEquals(680, state("note_block", "instrument=harp,note=0,powered=true"))
        assertEquals(681, note.default)
        assertEquals(681, state("note_block", "instrument=harp,note=0,powered=false"))
        assertEquals(1604, state("note_block", "instrument=trumpet_oxidized,note=12,powered=true"))
        assertEquals(2029, state("note_block", "instrument=custom_head,note=24,powered=false"))
    }

    @Test
    fun fences() {
        val fence = block("oak_fence")
        assertEquals(listOf(337, 32, 9048, 9079), listOf(fence.id, fence.count, fence.base, fence.default))
        assertEquals(9048, state("oak_fence", "east=true,north=true,south=true,waterlogged=true,west=true"))
        assertEquals(9079, state("oak_fence", "east=false,north=false,south=false,waterlogged=false,west=false"))
        assertEquals(9058, state("oak_fence", "east=true,north=false,south=true,waterlogged=false,west=true"))
        for ((name, reg, default) in listOf(Triple("nether_brick_fence", 436, 11513), Triple("spruce_fence", 701, 16507), Triple("bamboo_fence", 710, 16795), Triple("crimson_fence", 989, 25267), Triple("warped_fence", 990, 25299))) {
            assertEquals(reg to default, block(name).id to block(name).default, name)
        }
    }

    @Test
    fun stairs() {
        val stairs = block("oak_stairs")
        assertEquals(listOf(244, 80, 5463, 5474, 5542), listOf(stairs.id, stairs.count, stairs.base, stairs.default, stairs.states.last))
        assertEquals(5474, state("oak_stairs", "facing=north,half=bottom,shape=straight,waterlogged=false"))
        assertEquals(5509, state("oak_stairs", "facing=west,half=top,shape=outer_left,waterlogged=true"))
        val wool = block("white_wool_stairs")
        assertEquals(listOf(167, 80, 2425, 2436), listOf(wool.id, wool.count, wool.base, wool.default))
    }

    @Test
    fun `chiseled bookshelf`() {
        val shelf = block("chiseled_bookshelf")
        assertEquals(listOf(222, 256, 3836, 3899, 4091), listOf(shelf.id, shelf.count, shelf.base, shelf.default, shelf.states.last))
        assertEquals(4050, state("chiseled_bookshelf", "facing=east,slot_0_occupied=true,slot_1_occupied=false,slot_2_occupied=true,slot_3_occupied=false,slot_4_occupied=false,slot_5_occupied=true"))
    }

    @Test
    fun `wall, hopper, jukebox, sign and icicle`() {
        val wall = block("cobblestone_wall")
        assertEquals(listOf(464, 324, 12136, 12139), listOf(wall.id, wall.count, wall.base, wall.default))
        assertEquals(12324, state("cobblestone_wall", "east=low,north=tall,south=none,up=false,waterlogged=true,west=tall"))

        val hopper = block("hopper")
        assertEquals(listOf(534, 10, 13493, 13493), listOf(hopper.id, hopper.count, hopper.base, hopper.default))
        assertEquals(13493, state("hopper", "enabled=true,facing=down"))
        assertEquals(13502, state("hopper", "enabled=false,facing=east"))

        val jukebox = block("jukebox")
        assertEquals(listOf(336, 4, 9044, 9047), listOf(jukebox.id, jukebox.count, jukebox.base, jukebox.default))
        assertEquals(9045, state("jukebox", "has_record=true,playlist_mode=false"))
        assertEquals(9046, state("jukebox", "has_record=false,playlist_mode=true"))

        val sign = block("oak_sign")
        assertEquals(listOf(254, 32, 6891, 6908), listOf(sign.id, sign.count, sign.base, sign.default))
        assertEquals(6908, state("oak_sign", "rotation=8,waterlogged=false"))

        val icicle = block("icicle")
        assertEquals(listOf(1247, 40, 35643, 35668), listOf(icicle.id, icicle.count, icicle.base, icicle.default))
        assertEquals(35668, state("icicle", "attached=false,thickness=tip,vertical_direction=up,waterlogged=false"))
        assertEquals(35653, state("icicle", "attached=true,thickness=frustum,vertical_direction=down,waterlogged=true"))
    }

    @Test
    fun `copper torches, bars, chains and lanterns`() {
        val torch = block("copper_torch")
        assertEquals(listOf(345, 1, 9094), listOf(torch.id, torch.count, torch.base))
        val wall = block("copper_wall_torch")
        assertEquals(listOf(346, 4, 9095, 9095, 9098), listOf(wall.id, wall.count, wall.base, wall.default, wall.states.last))

        collection("copper_bars", 396, 10137, 32, 31)
        assertEquals(10392, block("waxed_oxidized_copper_bars").default)
        assertEquals(10144, state("copper_bars", "east=true,north=true,south=false,waterlogged=false,west=false"))

        collection("copper_chain", 405, 10399, 6, 3)
        assertEquals(10444, block("waxed_oxidized_copper_chain").default)
        assertEquals(10445, state("waxed_oxidized_copper_chain", "axis=z,waterlogged=true"))

        collection("copper_lantern", 951, 25031, 4, 3)
        assertEquals(25062, block("waxed_oxidized_copper_lantern").default)
        assertEquals(25040, state("weathered_copper_lantern", "hanging=true,waterlogged=false"))
    }

    @Test
    fun `copper family`() {
        collection("copper_block", 1148, 33216, 1, 0)
        assertEquals(33223, block("waxed_oxidized_copper").base)
        assertEquals(33224, block("copper_ore").base)
        assertEquals(33225, block("deepslate_copper_ore").base)
        assertEquals(1157, block("deepslate_copper_ore").id)
        collection("cut_copper", 1158, 33226, 1, 0)
        assertEquals(33233, block("waxed_oxidized_cut_copper").base)
        collection("chiseled_copper", 1166, 33234, 1, 0)
        assertEquals(33241, block("waxed_oxidized_chiseled_copper").base)

        collection("cut_copper_stairs", 1174, 33242, 80, 11)
        assertEquals(listOf(33802, 33813), block("waxed_oxidized_cut_copper_stairs").let { listOf(it.base, it.default) })
        assertEquals(33267, state("cut_copper_stairs", "facing=south,half=top,shape=inner_right,waterlogged=false"))

        collection("cut_copper_slab", 1182, 33882, 6, 3)
        assertEquals(listOf(33924, 33927), block("waxed_oxidized_cut_copper_slab").let { listOf(it.base, it.default) })

        collection("copper_door", 1190, 33930, 64, 11)
        assertEquals(listOf(34378, 34389), block("waxed_oxidized_copper_door").let { listOf(it.base, it.default) })
        assertEquals(34158, state("oxidized_copper_door", "facing=west,half=upper,hinge=right,open=true,powered=true"))

        collection("copper_trapdoor", 1198, 34442, 64, 15)
        assertEquals(listOf(34890, 34905), block("waxed_oxidized_copper_trapdoor").let { listOf(it.base, it.default) })
        assertEquals(34812, state("waxed_exposed_copper_trapdoor", "facing=east,half=top,open=true,powered=false,waterlogged=true"))

        collection("copper_grate", 1206, 34954, 2, 1)
        assertEquals(listOf(34968, 34969), block("waxed_oxidized_copper_grate").let { listOf(it.base, it.default) })
        assertEquals(34966, state("waxed_weathered_copper_grate", "waterlogged=true"))

        collection("copper_bulb", 1214, 34970, 4, 3)
        assertEquals(listOf(34998, 35001), block("waxed_oxidized_copper_bulb").let { listOf(it.base, it.default) })
        assertEquals(34975, state("exposed_copper_bulb", "lit=true,powered=false"))

        collection("copper_chest", 1222, 35002, 24, 1)
        assertEquals(listOf(35170, 35171), block("waxed_oxidized_copper_chest").let { listOf(it.base, it.default) })
        assertEquals(35073, state("weathered_copper_chest", "facing=east,type=right,waterlogged=false"))

        collection("copper_golem_statue", 1230, 35194, 32, 1)
        assertEquals(listOf(35418, 35419), block("waxed_oxidized_copper_golem_statue").let { listOf(it.base, it.default) })
        assertEquals(35222, state("copper_golem_statue", "copper_golem_pose=star,facing=west,waterlogged=true"))

        collection("lightning_rod", 1238, 35450, 24, 19)
        assertEquals(listOf(35618, 35637), block("waxed_oxidized_lightning_rod").let { listOf(it.base, it.default) })
        assertEquals(35639, state("waxed_oxidized_lightning_rod", "facing=down,powered=true,waterlogged=false"))

        val raw = block("raw_copper_block")
        assertEquals(listOf(1289, 1, 37545), listOf(raw.id, raw.count, raw.base))
    }

    @Test
    fun `registration order quirks`() {
        assertEquals(20, block("pale_oak_wood").id)
        assertEquals(71, block("stripped_oak_log").id)
        assertEquals(listOf(288, 289), listOf(block("crimson_hanging_sign").id, block("warped_hanging_sign").id))
        assertEquals(listOf(303, 304), listOf(block("crimson_wall_hanging_sign").id, block("warped_wall_hanging_sign").id))
        assertEquals(674, block("stone_slab").id)
        assertEquals(listOf("polished_granite_slab", "diorite_slab"), listOf(table[911]!!, table[923]!!).map { it.identifier.path })
        assertEquals(listOf("polished_granite_stairs", "diorite_stairs"), listOf(table[897]!!, table[910]!!).map { it.identifier.path })
    }

    @Test
    fun `non zero defaults`() {
        fun default(name: String) = block(name).let { table.values(it.default)!! }
        assertEquals("8", default("oak_sign")["rotation"])
        assertEquals("8", default("white_banner")["rotation"])
        assertEquals("0", default("player_head")["rotation"])
        for (name in listOf("tube_coral", "tube_coral_fan", "tube_coral_wall_fan", "sea_pickle", "conduit")) assertEquals("true", default(name)["waterlogged"], name)
        for (name in listOf("end_rod", "shulker_box", "amethyst_cluster", "lightning_rod")) assertEquals("up", default(name)["facing"], name)
        assertEquals("south", default("observer")["facing"])
        assertEquals(values("enabled=true,facing=down"), default("hopper"))
        assertEquals("15", default("light")["level"])
        assertEquals("7", default("oak_leaves")["distance"])
        assertEquals("7", default("scaffolding")["distance"])
        for (name in listOf("redstone_torch", "redstone_wall_torch", "campfire", "soul_campfire")) assertEquals("true", default(name)["lit"], name)
        assertEquals("true", default("cobblestone_wall")["up"])
        assertEquals("true", default("pale_moss_carpet")["bottom"])
        assertEquals("true", default("pale_hanging_moss")["tip"])
        assertEquals("true", default("bubble_column")["drag"])
        for (name in listOf("brown_mushroom_block", "red_mushroom_block", "mushroom_stem")) assertEquals(block(name).base, block(name).default, name)
        assertEquals("load", default("structure_block")["mode"])
        assertEquals("north_up", default("jigsaw")["orientation"])
        assertEquals("north_up", default("crafter")["orientation"])
    }

    @Test
    fun `omitted and invalid values`() {
        assertEquals(block("oak_stairs").base, block("oak_stairs").state(emptyMap()))
        assertEquals(-1, state("oak_stairs", "facing=up"))
        assertEquals(1, block("stone").state(values("unknown=1")))
    }
}
