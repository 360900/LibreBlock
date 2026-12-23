/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.world.chunk.light.section

import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.chunk.light.engine.LightEngine
import org.libreblock.data.world.chunk.light.engine.LightLayer
import org.libreblock.data.world.chunk.light.engine.LightStorage.Companion.column
import org.libreblock.data.world.chunk.light.engine.LightStorage.Companion.key
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.data.world.positions.SectionHeight
import org.libreblock.data.world.positions.SectionPosition

/** Published light of one section, as queries see it. */
class SectionLight(
    val chunk: Chunk,
    val height: SectionHeight,
) {
    @Volatile
    private var resolved: Snapshot? = null

    internal fun snapshot(): Snapshot {
        val engine = chunk.world.light
        val revision = engine.revision
        resolved?.let { if (it.revision == revision) return it }
        return resolve(engine, chunk.position.x, height, chunk.position.z, revision).also { resolved = it }
    }

    operator fun get(position: InSectionPosition): LightLevel = snapshot()[position]

    internal class Snapshot(
        val revision: Int,
        private val block: LightLayer?,
        private val sky: LightLayer?,
        private val row: Boolean,
        private val defaultSky: Int,
    ) {
        fun sameLayers(other: Snapshot) = this === other || (block === other.block && sky === other.sky && row == other.row && defaultSky == other.defaultSky)

        operator fun get(position: InSectionPosition): LightLevel {
            val block = block?.get(position.index) ?: 0
            val sky = sky?.get(if (row) position.index and 0xFF else position.index) ?: defaultSky
            return LightLevel(block, sky)
        }
    }

    companion object {
        /** The light engine also publishes sections outside the loaded terrain. */
        internal fun snapshot(engine: LightEngine, position: SectionPosition): Snapshot =
            resolve(engine, position.x, position.y, position.z, engine.revision)

        private fun resolve(engine: LightEngine, x: Int, height: SectionHeight, z: Int, revision: Int): Snapshot {
            val section = key(x, height, z)
            val block = engine.block.published[section]
            if (!engine.hasSky) return Snapshot(revision, block, null, false, 0)
            val sky = engine.sky
            val top = sky.publishedTops[column(x, z)]
            if (top == null || height >= top) return Snapshot(revision, block, null, false, 15)
            sky.published[section]?.let { return Snapshot(revision, block, it, false, 0) }
            for (above in height + 1 until top) {
                val layer = sky.published[key(x, above, z)] ?: continue
                return Snapshot(revision, block, layer, true, 0)
            }
            return Snapshot(revision, block, null, false, 15)
        }
    }
}
