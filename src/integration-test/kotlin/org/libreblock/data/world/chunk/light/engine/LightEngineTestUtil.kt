/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.world.chunk.light.engine

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.Halves
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.world.World
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.chunk.chunk.ChunkData
import org.libreblock.data.world.chunk.light.LightData
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.test.IT
import java.util.BitSet

/** Worlds and states for the test vectors of spec `light/engine`. */
object LightEngineTestUtil {
    val DIMENSION = DimensionProperties(minY = -64, height = 384)

    fun state(id: String): BlockState = IT.REGISTRIES.block["minecraft:$id"]!!.states.default

    val STONE get() = state("stone")
    val TORCH get() = state("torch")
    val GLOWSTONE get() = state("glowstone")
    val WATER get() = state("water")
    val GLASS get() = state("glass")
    val LEAVES get() = state("oak_leaves")
    val BOTTOM_SLAB get() = state("oak_slab").withProperties(BlockProperties.SLAB_TYPE to Halves.LOWER, BlockProperties.WATERLOGGED to false)
    val TOP_SLAB get() = state("oak_slab").withProperties(BlockProperties.SLAB_TYPE to Halves.UPPER, BlockProperties.WATERLOGGED to false)

    fun world(sky: Boolean = true): World = SessionTestUtil.createSession(light = sky, dimension = DIMENSION).world

    /** Chunk data with [states] at the given cells (chunk-local x and z, world y). */
    fun data(vararg states: Pair<Triple<Int, Int, Int>, BlockState>): ChunkData {
        val blocks = arrayOfNulls<Array<BlockState?>?>(DIMENSION.sections)
        for ((position, state) in states) {
            val (x, y, z) = position
            val section = blocks[(y shr 4) - DIMENSION.minSection] ?: arrayOfNulls<BlockState?>(ChunkSize.BLOCKS_PER_SECTION).also { blocks[(y shr 4) - DIMENSION.minSection] = it }
            section[InSectionPosition(x, y and 0x0F, z).index] = state
        }
        return ChunkData(blocks = blocks)
    }

    private fun bit(sy: Int) = sy - DIMENSION.minSection + 1

    /** Light a vanilla server sends for a W chunk: sky 0 below the stone, 15 above it, no block light. */
    private fun light(): LightData {
        val sky = BitSet()
        val empty = BitSet()
        for (sy in -1..1) {
            sky.set(bit(sy))
            empty.set(bit(sy))
        }
        val below = ByteArray(LightLayer.SIZE)
        val stone = ByteArray(LightLayer.SIZE) { if (it < LightLayer.ROW) 0 else 0xFF.toByte() }
        val above = ByteArray(LightLayer.SIZE) { 0xFF.toByte() }
        return LightData(sky, BitSet(), BitSet(), empty, listOf(below, stone, above), emptyList())
    }

    /** Setup W: chunks −1..1 loaded and lit, stone at y 0, light handed over by chunk light tasks. */
    fun w(lit: (ChunkPosition) -> Boolean = { true }): World {
        val world = world()
        val layer = Array(256) { Triple(it and 0x0F, 0, it shr 4) to STONE }
        for (x in -1..1) for (z in -1..1) world.chunks[ChunkPosition(x, z)] = data(*layer)
        for (x in -1..1) for (z in -1..1) world.lightTasks.chunk(ChunkPosition(x, z), light())
        world.lightTasks.frame()
        for (x in -1..1) for (z in -1..1) if (!lit(ChunkPosition(x, z))) world.light.setLit(ChunkPosition(x, z), false)
        return world
    }

    fun SkyLightStorage.lowest(value: Int) = this::lowest.forceSet(value)

    /** Stores a section directly, without neighbours or marks. */
    fun LightStorage.store(sx: Int, sy: Int, sz: Int, layer: LightLayer = LightLayer()) {
        layers[LightStorage.key(sx, sy, sz)] = layer
    }

    fun LightStorage.set(x: Int, y: Int, z: Int, level: Int) {
        layerAt(x, y, z)!![LightStorage.index(x, y, z)] = level
    }

    class Entry(val x: Int, val y: Int, val z: Int, val level: Int, val directions: Int, val emission: Boolean, val shapeless: Boolean) {
        override fun toString() = "($x, $y, $z) level $level directions ${directions.toString(2)} emission $emission shapeless $shapeless"
    }

    fun LightQueue.drain(): List<Entry> {
        val entries = ArrayList<Entry>()
        while (!empty) {
            val position = position
            val entry = entry
            entries += Entry(CheckSet.x(position), CheckSet.y(position), CheckSet.z(position), LightQueue.level(entry), LightQueue.directions(entry), LightQueue.emission(entry), LightQueue.shapeless(entry))
            poll()
        }
        return entries
    }
}
