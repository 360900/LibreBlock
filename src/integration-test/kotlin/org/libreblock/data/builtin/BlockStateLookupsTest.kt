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

import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.entities.data.types.BlockStateEntityDataType
import org.libreblock.data.entities.data.types.OptionalBlockStateEntityDataType
import org.libreblock.data.Axes
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.BlockProperties.getFacing
import org.libreblock.data.registries.blocks.properties.BlockProperty
import org.libreblock.data.registries.blocks.properties.EnumProperty
import org.libreblock.data.registries.blocks.properties.primitives.NamedProperty
import org.libreblock.data.registries.blocks.registry.BlockStateRegistry
import org.libreblock.data.registries.blocks.registry.codec.BlockStateDataCodec
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.manager.PropertyStateManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.particle.data.BlockParticleData
import org.libreblock.data.registries.item.behavior.BlockPredicates
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.InChunkPosition
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.chunk.chunk.ChunkData
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkPacketUtil
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.protocol.packets.s2c.play.block.AddTransientBlockS2CP
import org.libreblock.protocol.packets.s2c.play.block.BlockS2CP
import org.libreblock.protocol.packets.s2c.play.block.BlocksS2CP
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.concat
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.long
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.varInt
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.varLong
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Spec `data/block-states`: the loaded 26.4 block registry, value order, cycling, copying and the wire and NBT forms. */
@Test(groups = ["registries"])
class BlockStateLookupsTest {
    private val registries get() = CreativeTestUtil.vanilla
    private val states get() = registries.blockState
    private val table get() = BlockStateTable

    private val session: PlaySession by lazy { SessionTestUtil.createSession().also { it.registries.parent = registries } }

    private fun buffer(vararg parts: ByteArray) = PlayInByteBuffer(concat(*parts), session)

    private fun state(id: Int) = states.forceGet(id)!!

    private fun state(name: String, values: String) = state(table[minecraft(name)]!!.state(values.split(",").associate { it.substringBefore("=") to it.substringAfter("=") }))

    private fun id(state: BlockState?) = states.getId(state)

    private fun fails(block: () -> Unit) = assertThrows(Throwable::class.java) { block() }

    private fun property(state: BlockState, name: String): BlockProperty<*> = (state.block.states as PropertyStateManager).properties.keys.first { it.name == name }

    private fun name(state: BlockState, property: String) = (state.block.states as PropertyStateManager).let { it.name(property(state, property), state.properties[property(state, property)]!!) }

    fun `registry follows the table`() {
        assertEquals(registries.block.size, 1311)
        assertEquals(states.size, 37840)
        for (block in table.blocks) {
            val loaded = registries.block.getOrNull(block.id)!!
            assertEquals(loaded.identifier, block.identifier)
            assertEquals(id(loaded.states.default), block.default, block.identifier.toString())
            for (id in block.states) {
                val state = state(id)
                assertEquals(state.block, loaded, "$id")
                assertEquals(id(state), id, "$id")
                val manager = loaded.states as? PropertyStateManager ?: continue
                assertEquals(state.properties.entries.associate { (property, value) -> property.name to manager.name(property, value) }, table.values(id), "$id")
            }
        }
    }

    fun `boundary states`() {
        assertEquals(state(0).block.identifier, minecraft("air"))
        assertNull(states.getOrNull(0))
        assertEquals(state(37839).block.identifier, minecraft("firefly_bush"))
        assertEquals(id(registries.block[minecraft("firefly_bush")]!!.states.default), 37839)
    }

    fun `canonical facing properties per domain`() {
        val barrel = registries.block[minecraft("barrel")]!!.states.default
        val hopper = registries.block[minecraft("hopper")]!!.states.default
        val stairs = state("oak_stairs", "facing=north,half=bottom,shape=straight,waterlogged=false")
        val furnace = state("furnace", "facing=north,lit=false")
        fun domain(state: BlockState, name: String): List<String> {
            val manager = state.block.states as PropertyStateManager
            val prop = property(state, name)
            return manager.properties[prop]!!.map { manager.name(prop, it) }
        }
        assertEquals(domain(barrel, "facing"), listOf("north", "east", "south", "west", "up", "down"))
        assertEquals(domain(hopper, "facing"), listOf("down", "north", "south", "west", "east"))
        assertEquals(domain(stairs, "facing"), listOf("north", "south", "west", "east"))
        assertEquals(property(barrel, "facing"), BlockProperties.FACING)
        assertEquals(property(hopper, "facing"), BlockProperties.FACING_HOPPER)
        assertEquals(property(stairs, "facing"), BlockProperties.FACING_HORIZONTAL)
        assertEquals(property(stairs, "facing"), property(furnace, "facing"))
        assertEquals(barrel.getFacing(), Directions.NORTH)
        assertEquals(hopper.getFacing(), Directions.DOWN)
        assertEquals(stairs.getFacing(), Directions.NORTH)

        // Domain-agnostic property operations use the state's own definition and its declared order.
        assertEquals(name(stairs.withProperties(BlockProperties.FACING to Directions.WEST), "facing"), "west")
        assertEquals(name(hopper.withProperties(BlockProperties.FACING to Directions.EAST), "facing"), "east")
        assertEquals(name(stairs.cycle(BlockProperties.FACING), "facing"), "south")
        assertEquals(name(hopper.cycle(BlockProperties.FACING), "facing"), "north")
        assertEquals(name(barrel.cycle(BlockProperties.FACING), "facing"), "east")
    }

    fun `exact domains are resolved from block data`() {
        val portal = state("nether_portal", "axis=x")
        val manager = portal.block.states as PropertyStateManager
        val axis = property(portal, "axis")
        assertEquals(manager.properties[axis]!!.map { manager.name(axis, it) }, listOf("x", "z"))
        assertTrue(axis != BlockProperties.AXIS)
        assertEquals(name(portal.withProperties(BlockProperties.AXIS to Axes.Z), "axis"), "z")
        assertEquals(name(portal.cycle(BlockProperties.AXIS), "axis"), "z")

        val comparator = state("comparator", "facing=north,mode=compare,powered=false")
        val structure = state("structure_block", "mode=load")
        val testBlock = state("test_block", "mode=start")
        assertEquals(property(comparator, "mode"), BlockProperties.COMPARATOR_MODE)
        assertEquals(property(structure, "mode"), BlockProperties.STRUCTURE_BLOCK_MODE)
        assertTrue(property(comparator, "mode") != property(structure, "mode"))
        assertTrue(property(testBlock, "mode") is NamedProperty)
        assertEquals(listOf("compare", "subtract"), (property(comparator, "mode") as EnumProperty<*>).domain.map { it.name.lowercase() })
        assertEquals(listOf("start", "log", "fail", "accept"), (property(testBlock, "mode") as NamedProperty).values)
    }

    fun `every property definition matches its declared domain`() {
        for (blockInfo in table.blocks) {
            val block = registries.block[blockInfo.identifier]!!
            val manager = block.states as? PropertyStateManager ?: continue
            for ((property, values) in manager.properties) {
                assertEquals(property.toList(), values.toList(), "${block.identifier} ${property.name}")
            }
        }
    }

    fun `every state schema resolves its properties to the declared table`() {
        for (blockInfo in table.blocks) {
            val block = registries.block[blockInfo.identifier]!!
            val manager = block.states as? PropertyStateManager ?: continue
            for ((property, values) in manager.properties) {
                assertEquals(values.map { manager.name(property, it) }, blockInfo.schema.properties.first { it.name == property.name }.values, "${block.identifier} ${property.name}")
            }
        }
    }

    fun `values are in declared order`() {
        val furnace = registries.block[minecraft("furnace")]!!.states as PropertyStateManager
        assertEquals(furnace.properties[property(furnace.default, "lit")]!!.toList(), listOf(true, false))
        val hopper = registries.block[minecraft("hopper")]!!.states as PropertyStateManager
        assertEquals(hopper.properties[property(hopper.default, "facing")]!!.map { hopper.name(property(hopper.default, "facing"), it) }, listOf("down", "north", "south", "west", "east"))
        val stairs = registries.block[minecraft("oak_stairs")]!!.states as PropertyStateManager
        assertEquals(stairs.properties[property(stairs.default, "facing")]!!.map { stairs.name(property(stairs.default, "facing"), it) }, listOf("north", "south", "west", "east"))
    }

    fun `cycling wraps`() {
        val unlit = registries.block[minecraft("furnace")]!!.states.default
        assertEquals(name(unlit, "lit"), "false")
        val lit = unlit.cycle(property(unlit, "lit"))
        assertEquals(name(lit, "lit"), "true")
        assertEquals(lit.cycle(property(lit, "lit")), unlit)

        val snow = state("snow", "layers=8")
        assertEquals(name(snow.cycle(property(snow, "layers")), "layers"), "1")
        assertEquals(name(state("snow", "layers=5").cycle(property(snow, "layers")), "layers"), "6")
    }

    fun `canonical string`() {
        assertEquals(state(5509).toString(), "minecraft:oak_stairs[facing=west,half=top,shape=outer_left,waterlogged=true]")
        assertEquals(state(6141).toString(), "minecraft:redstone_wire[east=side,north=up,power=15,south=none,west=side]")
        assertEquals(state(1).toString(), "minecraft:stone")
    }

    fun `copying properties`() {
        val source = state("oak_stairs", "facing=west,half=top,shape=outer_left,waterlogged=true")
        assertEquals(id(source), 5509)
        assertEquals(id(state("oak_slab", "type=double,waterlogged=false").copy(source)), 16006)
        assertEquals(id(registries.block[minecraft("cut_copper_stairs")]!!.states.default.copy(source)), 33288)
        assertEquals(id(registries.block[minecraft("oak_slab")]!!.states.default.copy(source)), 16004)
        assertEquals(registries.block[minecraft("stone")]!!.states.default.copy(source), state(1))
    }

    fun `full and compact data forms`() {
        val sign = BlockStateDataCodec.decode(registries, mapOf("id" to "minecraft:oak_sign", "properties" to mapOf("rotation" to "bad", "extra" to "1")))
        assertEquals(id(sign), 6908)
        assertEquals(id(BlockStateDataCodec.decode(registries, mapOf("id" to "minecraft:oak_sign", "properties" to mapOf("rotation" to "3")))), 6891 + 3 * 2 + 1)
        assertEquals(id(BlockStateDataCodec.decode(registries, mapOf("id" to "minecraft:oak_sign", "properties" to "bad"))), 6908)
        assertEquals(id(BlockStateDataCodec.decode(registries, mapOf("id" to "minecraft:oak_sign"))), 6908)
        assertEquals(id(BlockStateDataCodec.decode(registries, "minecraft:oak_sign")), 6908)
        assertEquals(id(BlockStateDataCodec.decode(registries, mapOf("id" to "minecraft:stone", "properties" to mapOf("x" to "y")))), 1)
        assertNull(BlockStateDataCodec.decode(registries, "minecraft:air"))

        assertEquals(BlockStateDataCodec.encode(state(1)), mapOf("id" to "minecraft:stone"))
        assertEquals(BlockStateDataCodec.encode(state(6908)), mapOf("id" to "minecraft:oak_sign", "properties" to mapOf("rotation" to "8", "waterlogged" to "false")))
        assertEquals(BlockStateDataCodec.encodeCompact(state(6908)), "minecraft:oak_sign")
        assertEquals(BlockStateDataCodec.encodeCompact(state(5509)), mapOf("id" to "minecraft:oak_stairs", "properties" to mapOf("facing" to "west", "half" to "top", "shape" to "outer_left", "waterlogged" to "true")))
        assertEquals(id(BlockStateDataCodec.decode(registries, BlockStateDataCodec.encodeCompact(state(5509)))), 5509)
    }

    fun `air variants stay distinguishable in block data but air states are null`() {
        val voidAir = states.forceGet(19478)
        val caveAir = states.forceGet(19479)
        assertTrue(voidAir != null && voidAir.block.identifier == minecraft("void_air"))
        assertTrue(caveAir != null && caveAir.block.identifier == minecraft("cave_air"))
        assertSame(states.getOrNull(19478), voidAir)
        assertSame(states.getOrNull(19479), caveAir)
        assertEquals(BlockStateDataCodec.decode(registries, "minecraft:cave_air")!!.block.identifier, minecraft("cave_air"))
        assertEquals(BlockStateDataCodec.decode(registries, mapOf("id" to "minecraft:void_air"))!!.block.identifier, minecraft("void_air"))
        assertNull(BlockStateDataCodec.decode(registries, "minecraft:air"))
        assertNull(BlockStateDataCodec.decode(registries, "minecraft:not_a_block"))
        assertNull(BlockStateDataCodec.decode(registries, mapOf("id" to "minecraft:not_a_block")))
        val air = registries.block.default!!
        assertEquals(air.identifier, minecraft("air"))
        assertEquals(registries.block.getOrDefault(-1), air)
        assertEquals(registries.block.getOrDefault(1311), air)
        assertEquals(registries.block.getOrDefault(minecraft("not_a_block")), air)
        assertEquals(registries.block.getOrDefault(0), air)
    }

    fun `strict wire lookups fail outside the states`() {
        for (id in listOf(-1, 37840)) {
            fails { BlockS2CP(buffer(long(0), varInt(id))) }
            fails { AddTransientBlockS2CP(buffer(long(0), varInt(id))) }
            fails { BlockStateEntityDataType.read(buffer(varInt(id))) }
        }
        assertEquals(id(BlockS2CP(buffer(long(0), varInt(37839))).state), 37839)
        assertNull(BlockS2CP(buffer(long(0), varInt(0))).state)
        assertNull(BlockStateEntityDataType.read(buffer(varInt(0))))
        assertEquals(BlockStateEntityDataType.read(buffer(varInt(19479)))!!.block.identifier, minecraft("cave_air"))
        assertEquals(BlockStateEntityDataType.read(buffer(varInt(19478)))!!.block.identifier, minecraft("void_air"))
        for (air in listOf(19479, 19478)) {
            assertEquals(id(BlockS2CP(buffer(long(0), varInt(air))).state), air)
            assertEquals(id(AddTransientBlockS2CP(buffer(long(0), varInt(air))).state), air)
        }
    }

    fun `chunk palettes preserve air variants`() {
        val dimension = DimensionProperties(minY = 0, height = 16)
        val chunkSession = ChunkFormatTestUtil.session(dimension)
        for ((id, path) in listOf(19478 to "void_air", 19479 to "cave_air")) {
            chunkSession.registries.blockState[id] = states.forceGet(id)!!
            val data = concat(byteArrayOf(0x10, 0, 0, 0, 0), varInt(id), byteArrayOf(0, 0))
            val section = ChunkPacketUtil.readSections(ChunkFormatTestUtil.buffer(chunkSession, data), dimension)[0]
            assertEquals(section.blocks!![0]!!.block.identifier.path, path)
        }
    }

    fun `air variants survive world updates and block predicates`() {
        val worldSession = SessionTestUtil.createSession(worldSize = 1)
        val cave = state(19479)
        val void = state(19478)
        val cavePosition = BlockPosition(0, 64, 0)
        val voidPosition = BlockPosition(1, 64, 0)
        assertFalse(worldSession.world.setBlock(cavePosition, cave))
        assertNull(worldSession.world[cavePosition.chunkPosition]!![cavePosition.sectionHeight])
        worldSession.world.setBlock(BlockPosition(2, 64, 0), state(1))
        assertTrue(worldSession.world.setBlock(cavePosition, cave))
        assertTrue(worldSession.world.setBlock(voidPosition, void))
        assertSame(worldSession.world[cavePosition], cave)
        assertSame(worldSession.world[voidPosition], void)
        val level = worldSession.camera.interactions.use.predictions.level
        fun matches(name: String, position: BlockPosition) = BlockPredicates.test(mapOf("type" to "matching_blocks", "blocks" to "minecraft:$name"), level, position)
        assertEquals(matches("cave_air", cavePosition), true)
        assertEquals(matches("void_air", voidPosition), true)
        assertEquals(matches("cave_air", voidPosition), false)
    }

    fun `loaded sections keep air variants only while they hold non-air blocks`() {
        val worldSession = SessionTestUtil.createSession(worldSize = 1)
        val world = worldSession.world
        val cave = state(19479)
        val void = state(19478)
        val stone = state(1)
        val sections = arrayOfNulls<Array<BlockState?>>(world.dimension.sections)
        val mixed = 4 - world.dimension.minSection
        sections[mixed] = arrayOfNulls<BlockState>(ChunkSize.BLOCKS_PER_SECTION).also { it[0] = cave; it[1] = void; it[2] = stone }
        sections[mixed + 1] = arrayOfNulls<BlockState>(ChunkSize.BLOCKS_PER_SECTION).also { it[0] = cave; it[1] = void }
        world.chunks.update(ChunkPosition(0, 0), ChunkData(blocks = sections), true)

        assertSame(world[BlockPosition(0, 64, 0)], cave)
        assertSame(world[BlockPosition(1, 64, 0)], void)
        assertSame(world[BlockPosition(2, 64, 0)], stone)
        assertTrue(world[ChunkPosition(0, 0)]!![5]!!.blocks.isEmpty)
        assertNull(world[BlockPosition(0, 80, 0)])
        assertNull(world[BlockPosition(1, 80, 0)])

        world.setBlock(BlockPosition(2, 64, 0), cave)
        assertTrue(world[ChunkPosition(0, 0)]!![4]!!.blocks.isEmpty)
        assertNull(world[BlockPosition(0, 64, 0)])
        assertNull(world[BlockPosition(2, 64, 0)])
    }

    fun `lenient lookups give air`() {
        assertNull(states.getOrNull(-1))
        assertNull(states.getOrNull(37840))
        assertEquals(states.getId(null), 0)
        assertEquals(BlockStateRegistry().getId(state(1)), 0)
    }

    fun `optional block state metadata`() {
        assertNull(OptionalBlockStateEntityDataType.read(buffer(varInt(0))))
        for (id in listOf(37840, -1)) assertEquals(OptionalBlockStateEntityDataType.read(buffer(varInt(id)))!!.block.identifier, minecraft("air"), "$id")
        assertEquals(OptionalBlockStateEntityDataType.read(buffer(varInt(1)))!!.block.identifier, minecraft("stone"))
        assertEquals(OptionalBlockStateEntityDataType.read(buffer(varInt(19479)))!!.block.identifier, minecraft("cave_air"))
        assertEquals(OptionalBlockStateEntityDataType.read(buffer(varInt(19478)))!!.block.identifier, minecraft("void_air"))
        val air = state(0)
        assertEquals(id(air), 0)
        assertNull(OptionalBlockStateEntityDataType.read(buffer(varInt(id(air)))))
        assertEquals(BlockParticleData.read(buffer(varInt(19479)), ParticleType(minecraft("block"))).blockState!!.block.identifier, minecraft("cave_air"))
    }

    private fun entry(value: Long) = BlocksS2CP(buffer(long(0), varInt(1), varLong(value))).updates.single()

    fun `section block entries are full varlongs`() {
        for (value in listOf(4387L, 154992639L, 17592186048512L, 8796093022208L, 1L shl 32, Long.MAX_VALUE, -1L)) {
            assertEquals(buffer(varLong(value)).readWideVarLong(), value)
        }
        assertEquals(buffer(varInt(2), varLong(1L shl 43), varLong(5)).readWideVarLongArray().toList(), listOf(1L shl 43, 5L))
        fails { buffer(varInt(3), varLong(1)).readWideVarLongArray() }
        fails { buffer(ByteArray(10) { 0x80.toByte() }, byteArrayOf(1)).readWideVarLong() }
    }

    fun `section block entries`() {
        val stone = entry(4387)
        assertEquals(4387L, 1L * 4096 + 0x123)
        assertEquals(stone.position, InChunkPosition(1, 3, 2))
        assertEquals(id(stone.state), 1)
        assertFalse(stone.unknown)

        val bush = entry(154992639)
        assertEquals(bush.position, InChunkPosition(15, 15, 15))
        assertEquals(id(bush.state), 37839)

        val wrapped = entry(17592186048512)
        assertEquals(wrapped.position, InChunkPosition(0, 0, 0))
        assertEquals(id(wrapped.state), 1)

        val negative = entry(8796093022208)
        assertTrue(negative.unknown)
        assertNull(negative.state)
        assertTrue(entry(154992640).unknown)
    }
}
