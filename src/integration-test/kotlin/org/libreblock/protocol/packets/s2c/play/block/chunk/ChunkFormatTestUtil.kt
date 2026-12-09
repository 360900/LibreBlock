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

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.reflection.ReflectionUtil.field
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.world.chunk.heightmap.ChunkHeightmaps
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.test.IT

object ChunkFormatTestUtil {
    val OVERWORLD = DimensionProperties(minY = -64, height = 384)
    private val ENTITY_BLOCKS = setOf("chest", "furnace", "oak_sign")
    private val REGISTRIES = PlaySession::registries.field

    /** 37840 block states and 68 biomes, the 26.4 sizes. */
    fun createRegistries(): Registries {
        val registries = Registries(false, IT.VERSION)
        val real = IT.REGISTRIES
        val stone = real.blockState.forceGet(1)!!
        val granite = real.blockState.forceGet(2)!!
        val polished = real.blockState.forceGet(3)!!
        for (id in 1 until 37840) {
            registries.blockState.set(id, when (id) {
                2 -> granite
                3 -> polished
                else -> stone
            })
        }
        for (id in 1 until real.blockState.size) {
            val state = real.blockState.forceGet(id) ?: continue
            if (state.block.identifier.path in ENTITY_BLOCKS) registries.blockState.set(id, state)
        }
        for (id in 0 until 68) {
            registries.biome.add(id, Biome(ResourceLocation("libreblock", "test_biome_$id"), 0.0f, 0.0f))
        }
        for (id in 0 until 256) {
            real.blockEntityType.getOrNull(id)?.let { registries.blockEntityType.add(id, it) }
        }
        return registries
    }

    fun session(dimension: DimensionProperties = OVERWORLD): PlaySession {
        val session = SessionTestUtil.createSession(dimension = dimension)
        REGISTRIES.set(session, createRegistries())
        val motion = Tag(setOf(IT.BLOCK_1.block))
        session.tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList<Block>(mapOf(ChunkHeightmaps.TAG_MOTION to motion, ChunkHeightmaps.TAG_MOTION_NO_LEAVES to motion))).unsafeCast())
        return session
    }

    fun buffer(session: PlaySession, bytes: ByteArray) = PlayInByteBuffer(bytes, session)

    fun blockId(session: PlaySession, path: String): Int {
        for (id in 1 until session.registries.blockState.size) {
            if (session.registries.blockState.forceGet(id)?.block?.identifier?.path == path) return id
        }
        throw IllegalArgumentException("Unknown block $path")
    }

    fun blockEntityType(session: PlaySession, path: String) = session.registries.blockEntityType[blockEntityTypeId(session, path)]

    fun blockEntityTypeId(session: PlaySession, path: String): Int {
        for (id in 0 until 256) {
            if (session.registries.blockEntityType.getOrNull(id)?.identifier?.path == path) return id
        }
        throw IllegalArgumentException("Unknown block entity type $path")
    }

    fun bytes(hex: String): ByteArray {
        val clean = hex.filterNot { it.isWhitespace() }
        return ByteArray(clean.length / 2) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    fun repeat(hex: String, count: Int): ByteArray {
        val byte = bytes(hex)
        return ByteArray(byte.size * count) { byte[it % byte.size] }
    }

    fun concat(vararg parts: ByteArray): ByteArray {
        val out = ByteArray(parts.sumOf { it.size })
        var offset = 0
        for (part in parts) {
            part.copyInto(out, offset)
            offset += part.size
        }
        return out
    }

    fun int(value: Int): ByteArray = byteArrayOf((value ushr 24).toByte(), (value ushr 16).toByte(), (value ushr 8).toByte(), value.toByte())

    fun long(value: Long): ByteArray = byteArrayOf(
        (value ushr 56).toByte(), (value ushr 48).toByte(), (value ushr 40).toByte(), (value ushr 32).toByte(),
        (value ushr 24).toByte(), (value ushr 16).toByte(), (value ushr 8).toByte(), value.toByte(),
    )

    fun varInt(value: Int): ByteArray {
        var value = value
        val out = ArrayList<Byte>()
        do {
            var byte = value and 0x7F
            value = value ushr 7
            if (value != 0) byte = byte or 0x80
            out += byte.toByte()
        } while (value != 0)
        return out.toByteArray()
    }

    fun varLong(value: Long): ByteArray {
        var value = value
        val out = ArrayList<Byte>()
        do {
            var byte = (value and 0x7F).toInt()
            value = value ushr 7
            if (value != 0L) byte = byte or 0x80
            out += byte.toByte()
        } while (value != 0L)
        return out.toByteArray()
    }
}
