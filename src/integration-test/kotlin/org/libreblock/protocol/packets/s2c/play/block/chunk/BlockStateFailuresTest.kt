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
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.Thicknesses
import org.libreblock.data.registries.blocks.properties.VerticalDirections
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.world.LevelEventTestUtil
import org.libreblock.data.world.ambient.AmbientDisplay
import org.libreblock.data.world.chunk.chunk.ChunkData
import org.libreblock.data.world.environment.AttributeModifier
import org.libreblock.data.world.environment.ConfiguredParticle
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.data.world.environment.Precipitation
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.InChunkPosition
import org.libreblock.gui.rendering.tint.sampler.BoxTintSampler
import org.libreblock.gui.rendering.tint.sampler.SingleTintSampler
import org.libreblock.gui.rendering.tint.sampler.TintSampler
import org.libreblock.gui.rendering.tint.sampler.gaussian.GaussianTintSampler
import org.libreblock.gui.rendering.tint.sampler.simple.SimpleTintSampler
import org.libreblock.gui.rendering.tint.tints.fluid.WaterTintProvider
import org.libreblock.input.interaction.InteractionSpecUtil
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.play.block.BlockS2CP
import org.libreblock.protocol.packets.s2c.play.block.BlocksS2CP
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.bytes
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.concat
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.int
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.long
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.varInt
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.varLong
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Spec `data/block-states` 6.4 and 6.5: when ids that are no state fail while chunk and block packets are handled. */
@Test(groups = ["chunk-format"])
class BlockStateFailuresTest {
    private val world = DimensionProperties(minY = 0, height = 256)
    private val small = DimensionProperties(minY = 0, height = 16)

    private fun fails(block: () -> Unit) = assertThrows(Throwable::class.java) { block() }

    private fun session(dimension: DimensionProperties = world) = ChunkFormatTestUtil.session(dimension).also { it.world.chunks.update(ChunkPosition(0, 0), ChunkData(), false) }

    private fun blocks(session: PlaySession, section: Long, vararg entries: Long) = BlocksS2CP(ChunkFormatTestUtil.buffer(session, concat(long(section), varInt(entries.size), *entries.map { varLong(it) }.toTypedArray())))

    private fun entry(state: Int, x: Int, y: Int, z: Int) = (state.toLong() shl 12) or (x shl 8 or (z shl 4) or y).toLong()

    private fun path(session: PlaySession, x: Int, y: Int, z: Int) = session.world[BlockPosition(x, y, z)]?.block?.identifier?.path

    fun `missing state fails at its entry`() {
        val session = session()
        val packet = blocks(session, 0, entry(1, 0, 0, 0), entry(37840, 0, 1, 0), entry(2, 0, 2, 0))
        assertEquals(entry(37840, 0, 0, 0), 154992640L)

        fails { packet.handle(session) }
        assertEquals(path(session, 0, 0, 0), "stone")
        assertNull(path(session, 0, 1, 0))
        assertNull(path(session, 0, 2, 0))
    }

    fun `missing state outside the level is ignored`() {
        val session = session()
        blocks(session, 20, entry(37840, 0, 0, 0), entry(1, 0, 1, 0)).handle(session)
        blocks(session, 0xFFFFF, entry(37840, 0, 0, 0), entry(1, 0, 1, 0)).handle(session)
        blocks(session, 0, entry(1, 0, 0, 0)).handle(session)
        assertEquals(path(session, 0, 0, 0), "stone")
    }

    fun `missing state at a prediction fails when it is acknowledged`() {
        val session = InteractionSpecUtil.create().session
        val predictions = session.predictions
        val first = BlockPosition(0, 65, 0)
        val second = BlockPosition(1, 65, 0)
        repeat(4) { predictions.predict { } }
        predictions.predict { assertEquals(it, 5); predictions.set(first, InteractionSpecUtil.stone(session)) }
        predictions.predict { }
        predictions.predict { assertEquals(it, 7); predictions.set(second, InteractionSpecUtil.stone(session)) }

        blocks(session, 4, entry(37840, 0, 1, 0)).handle(session)
        assertTrue(predictions[first]!!.unknown)

        predictions.acknowledge(4)
        assertNotNull(predictions[first])
        fails { predictions.acknowledge(6) }
        assertNull(predictions[first])
        assertEquals(predictions[second]!!.sequence, 7)
        assertEquals(session.world[second], InteractionSpecUtil.stone(session))
    }

    /** One level chunk with light packet for column [x] with a single [section]. */
    private fun chunk(session: PlaySession, section: ByteArray, x: Int = 0) = ChunkS2CP(ChunkFormatTestUtil.buffer(session, concat(int(x), int(0), bytes("00"), varInt(section.size), section, ByteArray(7))))

    private fun direct(nonAir: Int, value: Long) = concat(bytes("00"), byteArrayOf(nonAir.toByte()), bytes("00 00 10"), long(value), ByteArray(1023 * 8), bytes("00 00"))

    private val indirect = concat(bytes("00 01 00 00 04 02"), varInt(1), varInt(37840), ByteArray(256 * 8), bytes("00 00"))

    fun `direct entry that is no state fails when it is looked up`() {
        val session = ChunkFormatTestUtil.session(small)
        val covered = concat(bytes("00 02 00 00 10"), long(40000), ByteArray(63 * 8), long(1), ByteArray(959 * 8), bytes("00 00"))
        chunk(session, covered).handle(session)
        fails { session.world[BlockPosition(0, 0, 0)] }
        fails { chunk(session, direct(1, 40000)).handle(session) }
    }

    fun `indirect palette id that is no state fails while handling`() {
        val session = ChunkFormatTestUtil.session(small)
        val packet = chunk(session, indirect)
        fails { packet.handle(session) }
    }

    fun `column outside the window is not parsed`() {
        val session = ChunkFormatTestUtil.session(small)
        session.world.chunks.setRadius(2)
        chunk(session, indirect, x = 6).handle(session)
        assertNull(session.world.chunks[ChunkPosition(6, 0)])
    }

    fun `single value palette id that is no state fails while handling`() {
        val session = ChunkFormatTestUtil.session(small)
        val packet = chunk(session, concat(bytes("00 01 00 00 00"), varInt(-1), bytes("00 00")))
        fails { packet.handle(session) }
    }

    fun `empty section hides a direct entry that is no state`() {
        val session = ChunkFormatTestUtil.session(small)
        chunk(session, direct(0, 40000)).handle(session)
        val chunk = session.world.chunks[ChunkPosition(0, 0)]!!
        assertNull(chunk[InChunkPosition(0, 0, 0)])
        assertNull(session.world[BlockPosition(0, 0, 0)])

        BlockS2CP(ChunkFormatTestUtil.buffer(session, concat(long(0), varInt(0)))).handle(session)
        assertNull(session.world[BlockPosition(0, 0, 0)])
        fails { BlockS2CP(ChunkFormatTestUtil.buffer(session, concat(long(0), varInt(1)))).handle(session) }
    }

    fun `empty section hides an invalid indirect palette`() {
        val session = ChunkFormatTestUtil.session(small)
        val section = concat(bytes("00 00 00 00 04 00"), ByteArray(256 * 8), bytes("00 00"))
        chunk(session, section).handle(session)
        val chunk = session.world.chunks[ChunkPosition(0, 0)]!!
        assertNull(chunk[InChunkPosition(0, 0, 0)])
        assertNull(session.world[BlockPosition(0, 0, 0)])
    }

    fun `indirect entry past the palette fails when it is looked up`() {
        val session = ChunkFormatTestUtil.session(small)
        val section = concat(bytes("00 01 00 00 04 01"), varInt(1), long(1), ByteArray(255 * 8), bytes("00 00"))
        chunk(session, section).handle(session)
        assertEquals(session.world[BlockPosition(1, 0, 0)]!!.block.identifier.path, "stone")
        fails { session.world[BlockPosition(0, 0, 0)] }
    }

    fun `negative block palette fails on lookup`() {
        val session = ChunkFormatTestUtil.session(small)
        val section = concat(bytes("00 01 00 00 05 FF FF FF FF 0F"), ByteArray(342 * 8), bytes("00 00"))
        fails { chunk(session, section).handle(session) }
    }

    fun `empty indirect biome palette fails when looked up and when biomes are resent`() {
        val session = ChunkFormatTestUtil.session(small)
        val section = concat(bytes("00 00 00 00 00 00 04 00"), ByteArray(256 * 8))
        chunk(session, section).handle(session)
        fails { session.world.biomes[BlockPosition(0, 0, 0)] }
        val error = runCatching { ChunkBiomeS2CP(ChunkFormatTestUtil.buffer(session, bytes("01 00 00 00 00 00 00 00 00 02 00 03"))).handle(session) }.exceptionOrNull()
        assertNotNull(error)
    }

    fun `invalid direct biome entry fails when it is looked up`() {
        val session = ChunkFormatTestUtil.session(small)
        val section = concat(bytes("00 00 00 00 00 00 09"), long(68), ByteArray(455 * 8))
        chunk(session, section).handle(session)
        fails { session.world.biomes[BlockPosition(0, 0, 0)] }
    }

    fun `invalid direct biome entry fails when biomes are resent`() {
        val session = ChunkFormatTestUtil.session(small)
        chunk(session, concat(bytes("00 00 00 00 00 00 00 00"))).handle(session)
        val entry = concat(bytes("09"), long(68), ByteArray(455 * 8))
        val packet = concat(bytes("01 00 00 00 00 00 00 00 00"), varInt(entry.size), entry)
        ChunkBiomeS2CP(ChunkFormatTestUtil.buffer(session, packet)).handle(session)
        fails { session.world.biomes[BlockPosition(0, 0, 0)] }
    }

    fun `indirect biome entry past the palette fails when it is looked up`() {
        val session = ChunkFormatTestUtil.session(small)
        val section = concat(bytes("00 00 00 00 00 00 04 01 00"), long(1), ByteArray(255 * 8))
        chunk(session, section).handle(session)
        fails { session.world.biomes[BlockPosition(0, 0, 0)] }
    }

    fun `negative biome palette fails on lookup`() {
        val session = ChunkFormatTestUtil.session(small)
        val section = concat(bytes("00 00 00 00 00 00 05 FF FF FF FF 0F"), ByteArray(342 * 8))
        chunk(session, section).handle(session)
        fails { session.world.biomes[BlockPosition(0, 0, 0)] }
    }

    private fun directBiomeSection(invalidIndex: Int): ByteArray {
        val longs = LongArray(456)
        longs[invalidIndex / 9] = 68L shl ((invalidIndex % 9) * 7)
        val data = ByteArray(longs.size * 8)
        for ((index, value) in longs.withIndex()) {
            val offset = index * 8
            for (byte in 0 until 8) data[offset + byte] = (value ushr (56 - byte * 8)).toByte()
        }
        return concat(bytes("00 00 00 00 00 00 09"), data)
    }

    fun `invalid direct biome entry does not crash rendering or ticking`() {
        val session = ChunkFormatTestUtil.session(small)
        session.registries.biome.add(67, Biome(minecraft("plains"), 0.8f, 0.4f, hasPrecipitation = true))
        val position = BlockPosition(2, 2, 2)
        chunk(session, directBiomeSection(546)).handle(session)
        val chunk = session.world.chunks[ChunkPosition(0, 0)]!!

        val samplers = listOf<TintSampler>(SingleTintSampler, BoxTintSampler(1), SimpleTintSampler(5), GaussianTintSampler(5))
        for (sampler in samplers) {
            session::error.forceSet(DataObserver(null))
            sampler.getFluidTint(chunk, position, WaterTintProvider)
            assertTrue(session.error is PacketHandleException)
        }

        session::error.forceSet(DataObserver(null))
        Precipitation.at(session.world, position.x, position.y, position.z)
        assertTrue(session.error is PacketHandleException)

        session::error.forceSet(DataObserver(null))
        session.world.environment.camera = { Vec3d(position.x + 0.5, position.y + 0.5, position.z + 0.5) }
        session.world.environment.tick()
        assertTrue(session.error is PacketHandleException)

        session.registries.biome.add(0, Biome(minecraft("evaporating"), 0.8f, 0.4f, attributes = mapOf(EnvironmentAttributes.WATER_EVAPORATES to AttributeModifier.Override(true), EnvironmentAttributes.DEFAULT_DRIPSTONE_PARTICLE to AttributeModifier.Override(ConfiguredParticle(minecraft("ash"))))))
        val tipPosition = BlockPosition(position.x, position.y - 2, position.z)
        session.world[tipPosition] = LevelEventTestUtil.customState(
            "pointed_dripstone",
            BlockProperties.VERTICAL_DIRECTION to VerticalDirections.DOWN,
            BlockProperties.DRIPSTONE_THICKNESS to Thicknesses.TIP,
        )
        val random = object : java.util.Random() {
            override fun nextFloat(): Float = 0.0f
        }

        session::error.forceSet(DataObserver(null))
        AmbientDisplay.visit(session, tipPosition, random)
        assertTrue(session.error is PacketHandleException)

        session::error.forceSet(DataObserver(null))
        session.world[position] = LevelEventTestUtil.customState("mud")
        AmbientDisplay.visit(session, tipPosition, random)
        assertTrue(session.error is PacketHandleException)
    }
}
