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

package org.libreblock.protocol.packets.s2c.play

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.entities.data.types.ParticlesEntityDataType
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.world.chunk.light.LightData
import org.libreblock.data.world.container.palette.palettes.ArrayPalette
import org.libreblock.protocol.packets.s2c.common.TagsS2CP
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.session
import org.libreblock.protocol.packets.s2c.play.block.chunk.BlockEntityReader
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkBiomeS2CP
import org.libreblock.protocol.packets.s2c.play.chat.CommandsS2CP
import org.libreblock.protocol.packets.s2c.play.debug.DebugSampleS2CP
import org.libreblock.protocol.packets.s2c.play.entity.spawn.EntityDestroyS2CP
import org.libreblock.protocol.packets.s2c.play.map.MapS2CP
import org.libreblock.protocol.packets.s2c.play.scoreboard.teams.AddTeamMemberS2CP
import org.libreblock.protocol.packets.s2c.play.tab.TabListS2CP
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.readChatType
import org.testng.Assert.assertThrows
import org.testng.annotations.Test

/** A list count above the bytes left, or a negative one, is a decode error and never an out-of-memory error. */
@Test(groups = ["packet"])
class ListCountTest {

    private fun fails(read: (PlayInByteBuffer) -> Any?, prefix: PlayOutByteBuffer.() -> Unit = {}) {
        val session = session()
        for (count in intArrayOf(Int.MAX_VALUE, -1)) {
            val data = PlayOutByteBuffer(session).apply(prefix).apply { writeVarInt(count); writeByte(0) }.toArray()
            assertThrows(Exception::class.java) { read(PlayInByteBuffer(data, session)) }
        }
    }

    fun commands() = fails(::CommandsS2CP)

    fun `chunk biomes`() = fails(::ChunkBiomeS2CP)

    fun `block entities`() = fails(BlockEntityReader::read)

    fun `map decorations`() = fails(::MapS2CP) { writeVarInt(1); writeByte(0); writeBoolean(false); writeBoolean(true) }

    fun `tab list entries`() = fails(::TabListS2CP) { writeByte(0) }

    fun `chat type parameters`() = fails(PlayInByteBuffer::readChatType) { writeVarInt(0); writeString("chat.type.text") }

    fun `light arrays`() = fails(LightData::read) { repeat(4) { writeVarInt(0) } }

    fun `tag entries`() = fails(::TagsS2CP) { writeVarInt(1); writeString("minecraft:item"); writeVarInt(1); writeString("minecraft:planks") }

    fun `removed entities`() = fails(::EntityDestroyS2CP)

    fun `team members`() = fails({ AddTeamMemberS2CP("team", it) })

    fun `debug samples`() = fails(::DebugSampleS2CP)

    fun `particle lists`() = fails(ParticlesEntityDataType::read)

    fun `palette above the bytes left`() {
        val data = PlayOutByteBuffer(session()).apply { writeVarInt(Int.MAX_VALUE); writeByte(0) }.toArray()
        assertThrows(Exception::class.java) { ArrayPalette<Biome>(session().registries.biome.unsafeCast(), 5).read(PlayInByteBuffer(data, session())) }
    }

    fun `component lists`() = fails(Codecs.list(Codecs.INT)::read)
}
