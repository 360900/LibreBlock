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

package org.libreblock.protocol.packets.s2c.play.block.chunk

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.block.sign.SignBlockEntity
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.synced.SyncedSchemas
import org.libreblock.data.world.biome.source.PalettedBiomeArray
import org.libreblock.data.world.chunk.update.SectionMarkEvent
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.chunk.chunk.BlockEntityData
import org.libreblock.data.world.chunk.chunk.ChunkData
import org.libreblock.data.world.chunk.chunk.ChunkSectionData
import org.libreblock.data.world.chunk.heightmap.ChunkHeightmaps
import org.libreblock.data.world.container.palette.PalettedContainerReader
import org.libreblock.data.world.container.palette.palettes.BiomePaletteFactory
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.InChunkPosition
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.tint.sampler.BiomeTintCache
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.bytes
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.concat
import org.libreblock.protocol.packets.s2c.play.block.chunk.light.ChunkLightS2CP
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.BitSet

@Test(groups = ["chunk-format"])
class ChunkPacketFormatTest {
    private val small = DimensionProperties(minY = 0, height = 16)

    fun `chunk with light packet`() {
        val session = ChunkFormatTestUtil.session(small)
        val body = concat(ByteArray(9), bytes("08"), ByteArray(15))

        ChunkS2CP(ChunkFormatTestUtil.buffer(session, body)).handle(session)

        val chunk = session.world.chunks[ChunkPosition(0, 0)]!!
        assertEquals(chunk.sections[0]!!.blocks[InSectionPosition(0, 0, 0)], null)
        assertEquals(chunk.biomeSource!!.get(InChunkPosition(0, 0, 0))!!.identifier.path, "test_biome_0")
        assertTrue(chunk.heightmaps[1]!!.all { it == 0 })
        assertTrue(chunk.heightmaps[4]!!.all { it == 0 })
        assertTrue(chunk.heightmaps[5]!!.all { it == 0 })

        session.world.lightTasks.frame()
        assertTrue(chunk.light.enabled)
        assertTrue(session.world.light.sky.pending.isEmpty())
        assertTrue(session.world.light.block.pending.isEmpty())
    }

    /** A chunk of [sections] stone sections whose sky light reaches one section below and above it. */
    private fun stoneChunk(sections: Int): ByteArray {
        val data = ChunkFormatTestUtil.repeat("10 00 00 00 00 01 00 00", sections)
        val longs = ChunkHeightmaps.longCount(sections * 16)
        return concat(ByteArray(8), bytes("01 04"), ChunkFormatTestUtil.varInt(longs), ByteArray(longs * 8), ChunkFormatTestUtil.varInt(data.size), data, bytes("00"), light(sections))
    }

    private fun light(sections: Int): ByteArray {
        val mask = BitSet().apply { set(0, sections + 2) }.toByteArray()
        val arrays = Array(sections + 2) { concat(ChunkFormatTestUtil.varInt(2048), ByteArray(2048) { -1 }) }
        return concat(ChunkFormatTestUtil.varInt(mask.size), mask, ByteArray(3), ChunkFormatTestUtil.varInt(sections + 2), *arrays, bytes("00"))
    }

    fun `chunks of another height load in a dimension with unreadable bounds`() {
        val valid = mapOf(
            "has_skylight" to true, "has_ceiling" to false, "has_ender_dragon_fight" to false, "coordinate_scale" to 1.0, "ambient_light" to 0.0f, "logical_height" to 128,
            "infiniburn" to emptyList<String>(), "monster_spawn_light_level" to 0, "monster_spawn_block_light_limit" to 0, "min_y" to -64, "height" to 384,
        )
        @Suppress("UNCHECKED_CAST")
        fun dimension(vararg changes: Pair<String, Any>) = DimensionProperties.deserialize(null, SyncedSchemas.decode(minecraft("dimension_type"), valid + changes) as Map<String, Any>)
        assertFalse(dimension().guessedBounds)
        assertFalse(dimension("ambient_light" to "dark").guessedBounds)
        val height = dimension("height" to "tall")
        val bottom = dimension("min_y" to 5)
        assertEquals(listOf(height.guessedBounds, height.minY, height.height), listOf(true, -64, 256))
        assertEquals(listOf(bottom.guessedBounds, bottom.minY, bottom.height), listOf(true, 0, 384))

        for (dimension in listOf(height, bottom)) for (sent in listOf(1, 8, 16, 24, 40)) {
            val session = ChunkFormatTestUtil.session(dimension)
            repeat(2) { ChunkS2CP(ChunkFormatTestUtil.buffer(session, stoneChunk(sent))).handle(session) }
            ChunkLightS2CP(ChunkFormatTestUtil.buffer(session, concat(ByteArray(2), light(sent)))).handle(session)
            val biomes = ChunkFormatTestUtil.repeat("00 03", sent)
            ChunkBiomeS2CP(ChunkFormatTestUtil.buffer(session, concat(bytes("01"), ByteArray(8), ChunkFormatTestUtil.varInt(biomes.size), biomes))).handle(session)
            session.world.lightTasks.frame()

            val chunk = session.world.chunks[ChunkPosition(0, 0)]!!
            for (section in 0 until dimension.sections) {
                val position = InChunkPosition(0, dimension.minY + section * 16, 0)
                assertEquals(chunk[position]?.block?.identifier?.path, if (section < sent) "stone" else null, "$sent $section")
                assertEquals(chunk.biomeSource!!.get(position)?.identifier?.path, if (section < sent) "test_biome_3" else null, "$sent $section")
            }
        }

        val strict = ChunkFormatTestUtil.session(DimensionProperties(minY = -64, height = 256))
        assertNotNull(runCatching { ChunkS2CP(ChunkFormatTestUtil.buffer(strict, stoneChunk(8))).handle(strict) }.exceptionOrNull())
        val torn = ChunkFormatTestUtil.session(height)
        val cut = concat(ByteArray(9), ChunkFormatTestUtil.varInt(12), ChunkFormatTestUtil.repeat("10 00 00 00 00 01 00 00", 2).copyOf(12), ByteArray(7))
        assertNotNull(runCatching { ChunkS2CP(ChunkFormatTestUtil.buffer(torn, cut)).handle(torn) }.exceptionOrNull())
    }

    fun `level chunk with light vectors`() {
        val session = ChunkFormatTestUtil.session(small)

        val empty = ChunkS2CP(ChunkFormatTestUtil.buffer(session, ByteArray(17)))
        assertEquals(empty.position, ChunkPosition(0, 0))
        assertTrue(empty.light.skyMask.isEmpty)
        assertTrue(empty.light.skyArrays.isEmpty())

        val negative = ChunkS2CP(ChunkFormatTestUtil.buffer(session, ByteArray(8) + bytes("FF FF FF FF 0F") + ByteArray(8)))
        assertEquals(negative.position, ChunkPosition(0, 0))
        assertTrue(negative.light.blockMask.isEmpty)
    }

    fun `sending a chunk again replaces sections and keeps omitted heightmaps`() {        val session = ChunkFormatTestUtil.session(small)
        val heightmap = concat(bytes("01 04 16"), ChunkFormatTestUtil.long(5), ByteArray(21 * 8))
        val stone = bytes("10 00 00 00 00 01 00 00")
        val first = concat(ChunkFormatTestUtil.int(0), ChunkFormatTestUtil.int(0), heightmap, ChunkFormatTestUtil.varInt(stone.size), stone, ByteArray(7))
        ChunkS2CP(ChunkFormatTestUtil.buffer(session, first)).handle(session)

        val chunk = session.world.chunks[ChunkPosition(0, 0)]!!
        assertEquals(chunk.sections[0]!!.blocks[InSectionPosition(0, 0, 0)]!!.block.identifier.path, "stone")
        assertEquals(chunk.heightmaps[4]!![0], 5)

        val air = bytes("00 00 00 00 00 00 00 00")
        val second = concat(ChunkFormatTestUtil.int(0), ChunkFormatTestUtil.int(0), bytes("00"), ChunkFormatTestUtil.varInt(air.size), air, ByteArray(7))
        ChunkS2CP(ChunkFormatTestUtil.buffer(session, second)).handle(session)

        assertNull(chunk.sections[0]!!.blocks[InSectionPosition(0, 0, 0)])
        assertEquals(chunk.heightmaps[4]!![0], 5)
    }

    fun `block entity entry`() {
        val session = ChunkFormatTestUtil.session(small)
        val entities = BlockEntityReader.read(ChunkFormatTestUtil.buffer(session, bytes("01 5D 00 46 01 00")))

        assertEquals(entities.size, 1)
        val entity = entities[0]
        assertEquals(entity.position.x, 5)
        assertEquals(entity.position.y, 70)
        assertEquals(entity.position.z, 13)
        assertEquals(2 * 16 + entity.position.x, 37)
        assertEquals(-1 * 16 + entity.position.z, -3)
        assertEquals(entity.type.identifier.path, "chest")
        assertNull(entity.nbt)
    }

    fun `block entity empty compound`() {
        val session = ChunkFormatTestUtil.session(small)
        val entities = BlockEntityReader.read(ChunkFormatTestUtil.buffer(session, bytes("01 5D 00 46 01 0A 00")))

        assertEquals(entities[0].nbt, emptyMap<String, Any>())
    }

    fun `block entity negative position`() {
        val session = ChunkFormatTestUtil.session(small)
        val entity = BlockEntityReader.read(ChunkFormatTestUtil.buffer(session, bytes("01 F0 FF F6 01 00")))[0]

        assertEquals(2 * 16 + entity.position.x, 47)
        assertEquals(entity.position.y, -10)
        assertEquals(-1 * 16 + entity.position.z, -16)
    }

    fun `block entity far outside the world does not wrap into it`() {
        val session = ChunkFormatTestUtil.session(small)
        val entities = BlockEntityReader.read(ChunkFormatTestUtil.buffer(session, bytes("02 5D 10 46 01 00 5D F7 CC 01 00")))

        assertEquals(entities.size, 0)
    }

    fun `block entity nbt at the byte quota`() {
        val session = ChunkFormatTestUtil.session()
        val entities = readEntityNbt(session, compoundWithByteArray(BlockEntityReader.MAX_NBT_BYTES - 136))

        assertEquals(entities.size, 1)
    }

    fun `block entity nbt above the byte quota`() {
        val session = ChunkFormatTestUtil.session()
        val nbt = compoundWithByteArray(BlockEntityReader.MAX_NBT_BYTES - 135)

        assertNotNull(runCatching { readEntityNbt(session, nbt) }.exceptionOrNull())
    }

    fun `block entity nbt quota counts accounted string sizes`() {
        val session = ChunkFormatTestUtil.session()
        val string = concat(bytes("FF FF"), ByteArray(65535) { 0x61 })
        val nbt = concat(bytes("0A 09 00 00 08"), ChunkFormatTestUtil.int(16), *Array(16) { string }, bytes("00"))

        assertNotNull(runCatching { readEntityNbt(session, nbt) }.exceptionOrNull())
    }

    fun `block entity nbt at the depth limit`() {
        val session = ChunkFormatTestUtil.session()
        val entities = readEntityNbt(session, nestedCompound(BlockEntityReader.MAX_NBT_DEPTH))

        assertEquals(entities.size, 1)
    }

    fun `block entity nbt above the depth limit`() {
        val session = ChunkFormatTestUtil.session()
        val nbt = nestedCompound(BlockEntityReader.MAX_NBT_DEPTH + 1)

        assertNotNull(runCatching { readEntityNbt(session, nbt) }.exceptionOrNull())
    }

    fun `sign entry keeps its data despite the block name mismatch`() {
        val session = ChunkFormatTestUtil.session()
        val blocks = arrayOfNulls<Array<BlockState?>?>(session.world.dimension.sections)
        val sign = session.registries.blockState.forceGet(ChunkFormatTestUtil.blockId(session, "oak_sign"))!!
        blocks[4 - session.world.dimension.minSection] = arrayOfNulls<BlockState?>(ChunkSize.BLOCKS_PER_SECTION).also {
            it[InSectionPosition(5, 6, 13).index] = sign
        }
        val data = ChunkData(
            blocks = blocks,
            blockEntities = listOf(BlockEntityData(InChunkPosition(5, 70, 13), ChunkFormatTestUtil.blockEntityType(session, "sign"), mapOf("is_waxed" to 1.toByte()))),
        )
        val chunk = session.world.chunks.update(ChunkPosition(0, 0), data, false)
        val entity = chunk.getBlockEntity(InChunkPosition(5, 70, 13)) as SignBlockEntity

        assertTrue(entity.waxed)
    }

    fun `chunk biomes packet`() {
        val session = ChunkFormatTestUtil.session(small)
        session.world.chunks.update(ChunkPosition(1, -2), ChunkData(), false)

        ChunkBiomeS2CP(ChunkFormatTestUtil.buffer(session, bytes("01 FF FF FF FE 00 00 00 01 02 00 03"))).handle(session)

        val chunk = session.world.chunks[ChunkPosition(1, -2)]!!
        assertEquals(chunk.biomeSource!!.get(InChunkPosition(0, 0, 0))!!.identifier.path, "test_biome_3")
    }

    fun `chunk biomes entry for an unloaded chunk is ignored`() {
        val session = ChunkFormatTestUtil.session(small)
        ChunkBiomeS2CP(ChunkFormatTestUtil.buffer(session, bytes("01 00 00 00 00 00 00 00 00 02 00 03"))).handle(session)

        assertNull(session.world.chunks[ChunkPosition(0, 0)])
    }

    private fun BiomeTintCache.get(x: Int, z: Int, color: Int) = get(this@ChunkPacketFormatTest, x * 16, 0, z * 16) { color }

    private fun fillTints(session: PlaySession): BiomeTintCache {
        val cache = session.world.biomes.tints
        for (x in -2..2) for (z in -2..2) cache.get(x, z, 1)
        return cache
    }

    private fun assertTints(cache: BiomeTintCache) {
        for (x in -2..2) for (z in -2..2) {
            assertEquals(cache.get(x, z, 2), if (x in -1..1 && z in -1..1) 2 else 1, "chunk $x $z")
        }
    }

    fun `chunk load invalidates the tint caches around it`() {
        val session = ChunkFormatTestUtil.session(small)
        val cache = fillTints(session)

        ChunkS2CP(ChunkFormatTestUtil.buffer(session, concat(ByteArray(9), bytes("08"), ByteArray(15)))).handle(session)

        assertTints(cache)
    }

    fun `out of range chunk load does not invalidate tint caches`() {
        val session = ChunkFormatTestUtil.session(small)
        session.world.chunks.setRadius(0) // storage radius = max(2, 0) + 3 = 5
        val cache = session.world.biomes.tints
        for (x in 5..7) for (z in -1..1) cache.get(x, z, 1)

        ChunkS2CP(ChunkFormatTestUtil.buffer(session, concat(bytes("00 00 00 06 00 00 00 00 00 08"), ByteArray(15)))).handle(session)

        for (x in 5..7) for (z in -1..1) {
            assertEquals(cache.get(x, z, 2), 1, "chunk $x $z")
        }
    }

    fun `chunk unload does not invalidate neighbouring tint caches`() {
        val session = ChunkFormatTestUtil.session(small)
        session.world.chunks.update(ChunkPosition(0, 0), ChunkData(), false)
        val cache = fillTints(session)

        session.world.chunks.unload(ChunkPosition(0, 0))

        for (x in -2..2) for (z in -2..2) {
            assertEquals(cache.get(x, z, 2), 1, "chunk $x $z")
        }
    }

    fun `chunk biomes entry for an unloaded chunk still invalidates and remeshes its neighbours`() {
        val session = createSession(dimension = small)
        val neighbour = session.world.chunks.update(ChunkPosition(1, 0), ChunkData(), false)
        neighbour.sections.create(0)
        val pig = Pig(session, session.registries.entityType[Pig]!!, EntityData(session), Vec3d(0.5, 0.5, 0.5), EntityRotation.EMPTY).apply { init() }
        session.world.entities.add(1, null, pig)
        assertFalse(pig.isTicking)
        val cache = fillTints(session)
        val marks = ArrayList<SectionPosition>()
        var tickingBeforeMark = false
        session.events.listen<SectionMarkEvent> {
            if (marks.isEmpty()) tickingBeforeMark = pig.isTicking
            marks += it.sections
        }

        ChunkBiomeS2CP(ChunkFormatTestUtil.buffer(session, bytes("01 00 00 00 00 00 00 00 00 02 00 03"))).handle(session)

        assertTints(cache)
        assertTrue(tickingBeforeMark)
        assertTrue(pig.isTicking)
        assertEquals(marks.toSet(), HashSet<SectionPosition>().apply { for (x in -1..1) for (z in -1..1) add(SectionPosition(x, 0, z)) })
    }

    fun `chunk biomes negative count`() {
        val session = ChunkFormatTestUtil.session(small)
        assertEquals(runCatching { ChunkBiomeS2CP(ChunkFormatTestUtil.buffer(session, bytes("FF FF FF FF 0F"))) }.exceptionOrNull() != null, true)
    }

    fun `chunk biomes negative size`() {
        val session = ChunkFormatTestUtil.session(small)
        val body = bytes("01 00 00 00 00 00 00 00 00 FF FF FF FF 0F")
        assertEquals(runCatching { ChunkBiomeS2CP(ChunkFormatTestUtil.buffer(session, body)) }.exceptionOrNull() != null, true)
    }

    fun `chunk biomes running out of bytes keeps earlier replacements`() {
        val session = ChunkFormatTestUtil.session(DimensionProperties(minY = 0, height = 32))
        val old = 9
        val oldBiome = session.registries.biome[old]!!
        val first = session.world.chunks.update(ChunkPosition(0, 0), ChunkData(biomeSource = source(oldBiome, 2)), false)
        val second = session.world.chunks.update(ChunkPosition(1, 0), ChunkData(biomeSource = source(oldBiome, 2)), false)
        val cached = session.registries.biome[7]!!
        first.sections.create(0)!!.biomes[InSectionPosition(0, 0, 0)] = cached

        val body = bytes("02 00 00 00 00 00 00 00 00 04 00 03 00 04 00 00 00 00 00 00 00 01 03 00 05 00")
        val error = runCatching { ChunkBiomeS2CP(ChunkFormatTestUtil.buffer(session, body)).handle(session) }.exceptionOrNull()

        assertNotNull(error)
        assertEquals(first.biomeSource!!.get(InChunkPosition(0, 0, 0))!!.identifier.path, "test_biome_3")
        assertEquals(first.biomeSource!!.get(InChunkPosition(0, 16, 0))!!.identifier.path, "test_biome_4")
        assertEquals(second.biomeSource!!.get(InChunkPosition(0, 0, 0))!!.identifier.path, "test_biome_5")
        assertEquals(second.biomeSource!!.get(InChunkPosition(0, 16, 0))!!.identifier.path, "test_biome_$old")
        assertEquals(first.sections[0]!!.biomes.getCached(InSectionPosition(0, 0, 0)), cached) // load step did not run
    }

    fun `biome replacement seeds from the old palette entry zero`() {
        val session = ChunkFormatTestUtil.session(small)
        val chunk = session.world.chunks.update(ChunkPosition(0, 0), ChunkData(), false)
        chunk.biomeSource = biomes(session, NO_IDS, 1)

        val body = bytes("01 00 00 00 00 00 00 00 00 02 00 03")
        assertNotNull(runCatching { ChunkBiomeS2CP(ChunkFormatTestUtil.buffer(session, body)).handle(session) }.exceptionOrNull())
        assertNotNull(runCatching { chunk.biomeSource!!.get(InChunkPosition(0, 0, 0)) }.exceptionOrNull())
    }

    fun `biome replacement needs only palette entry zero`() {
        val outOfPalette = concat(bytes("01 01 00"), ChunkFormatTestUtil.long(1), ByteArray(63 * 8))
        val unknownDirect = concat(bytes("FF"), ChunkFormatTestUtil.long(0x7F), ByteArray(455 * 8))
        for (old in listOf(outOfPalette, unknownDirect)) {
            val session = ChunkFormatTestUtil.session(small)
            val chunk = session.world.chunks.update(ChunkPosition(0, 0), ChunkData(), false)
            chunk.biomeSource = biomes(session, old, 1)

            ChunkBiomeS2CP(ChunkFormatTestUtil.buffer(session, bytes("01 00 00 00 00 00 00 00 00 02 00 03"))).handle(session)
            assertEquals(chunk.biomeSource!!.get(InChunkPosition(0, 0, 0))!!.identifier.path, "test_biome_3")
        }
    }

    fun `section replacement before a biome lookup error`() {
        val session = ChunkFormatTestUtil.session(small)
        val chunk = session.world.chunks.update(ChunkPosition(0, 0), ChunkData(), false)
        chunk.sections.create(0)!!.blocks[InSectionPosition(0, 0, 0)] = IT.BLOCK_1
        chunk.biomeSource = biomes(session, NO_IDS, 1)

        // section: non-air 0, fluid 0, block single air, biome indirect with no ids
        val section = bytes("00 00 00 00 00 00 00 03")
        val body = concat(ByteArray(9), ChunkFormatTestUtil.varInt(section.size), section, ByteArray(7))
        assertNotNull(runCatching { ChunkS2CP(ChunkFormatTestUtil.buffer(session, body)).handle(session) }.exceptionOrNull())
        assertNull(chunk.sections[0]!!.blocks[InSectionPosition(0, 0, 0)])
    }

    fun `biome lookup error leaves later sections unreplaced`() {
        val session = ChunkFormatTestUtil.session(DimensionProperties(minY = 0, height = 32))
        val chunk = session.world.chunks.update(ChunkPosition(0, 0), ChunkData(), false)
        chunk.sections.create(0)!!.blocks[InSectionPosition(0, 0, 0)] = IT.BLOCK_1
        chunk.sections.create(1)!!.blocks[InSectionPosition(0, 0, 0)] = IT.BLOCK_1
        chunk.biomeSource = biomes(session, NO_IDS, 2)

        val section = bytes("00 00 00 00 00 00 00 03")
        val body = concat(ByteArray(9), ChunkFormatTestUtil.varInt(section.size * 2), section, section, ByteArray(7))
        assertNotNull(runCatching { ChunkS2CP(ChunkFormatTestUtil.buffer(session, body)).handle(session) }.exceptionOrNull())
        assertNull(chunk.sections[0]!!.blocks[InSectionPosition(0, 0, 0)])
        assertEquals(chunk.sections[1]!!.blocks[InSectionPosition(0, 0, 0)], IT.BLOCK_1)
    }

    fun `biome read error keeps earlier sections and the blocks of its section`() {
        val session = ChunkFormatTestUtil.session(DimensionProperties(minY = 0, height = 32))
        val chunk = session.world.chunks.update(ChunkPosition(0, 0), ChunkData(), false)
        chunk.sections.create(1)!!.blocks[InSectionPosition(0, 0, 0)] = IT.BLOCK_1
        chunk.biomeSource = source(session.registries.biome[7]!!, 2)

        val sections = bytes("10 00 00 00 00 01 00 03 00 00 00 00 00 00 00 7F")
        val body = concat(ByteArray(9), ChunkFormatTestUtil.varInt(sections.size), sections, ByteArray(7))
        assertNotNull(runCatching { ChunkS2CP(ChunkFormatTestUtil.buffer(session, body)).handle(session) }.exceptionOrNull())
        assertEquals(chunk.sections[0]!!.blocks[InSectionPosition(0, 0, 0)]!!.block.identifier.path, "stone")
        assertEquals(chunk.biomeSource!!.get(InChunkPosition(0, 0, 0))!!.identifier.path, "test_biome_3")
        assertNull(chunk.sections[1]!!.blocks[InSectionPosition(0, 0, 0)])
        assertEquals(chunk.biomeSource!!.get(InChunkPosition(0, 16, 0))!!.identifier.path, "test_biome_7")
    }

    private fun readEntityNbt(session: PlaySession, nbt: ByteArray): List<BlockEntityData> {
        return BlockEntityReader.read(ChunkFormatTestUtil.buffer(session, concat(bytes("01 00 00 00 01"), nbt)))
    }

    private fun compoundWithByteArray(size: Int): ByteArray {
        return concat(bytes("0A 07 00 00"), ChunkFormatTestUtil.int(size), ByteArray(size), bytes("00"))
    }

    private fun nestedCompound(levels: Int): ByteArray {
        return concat(bytes("0A"), ChunkFormatTestUtil.repeat("0A 00 00", levels - 1), ByteArray(levels))
    }

    private fun biomes(session: PlaySession, container: ByteArray, sections: Int): PalettedBiomeArray {
        return PalettedBiomeArray(arrayOfNulls(sections), 0, 4).apply {
            for (index in 0 until sections) set(index, PalettedContainerReader.compact<Biome>(ChunkFormatTestUtil.buffer(session, container), session.registries.biome.unsafeCast(), BiomePaletteFactory))
        }
    }

    private fun source(biome: Biome, sections: Int): PalettedBiomeArray {
        return PalettedBiomeArray(Array<Array<Biome?>?>(sections) { Array<Biome?>(4096) { biome } }, 0, 4)
    }

    private companion object {
        val NO_IDS = concat(bytes("01 00"), ByteArray(64 * 8))
    }
}
