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
import org.libreblock.data.world.chunk.light.engine.LightLayer
import org.libreblock.data.world.chunk.light.engine.LightStorage.Companion.column
import org.libreblock.data.world.chunk.light.engine.LightStorage.Companion.key
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.data.world.positions.SectionHeight

/** Published light of one light section, as queries see it (spec `light/engine` section 6). */
class SectionLight(
    val chunk: Chunk,
    val height: SectionHeight,
) {
    @Volatile
    private var resolved: Resolved? = null

    private fun resolve(): Resolved {
        val engine = chunk.world.light
        val revision = engine.revision
        resolved?.let { if (it.revision == revision) return it }
        val x = chunk.position.x
        val z = chunk.position.z
        val block = engine.block.published[key(x, height, z)]
        val resolved = if (!engine.hasSky) Resolved(revision, block, null, false, 0) else sky(revision, block, x, z)
        this.resolved = resolved
        return resolved
    }

    private fun sky(revision: Int, block: LightLayer?, x: Int, z: Int): Resolved {
        val sky = chunk.world.light.sky
        val top = sky.publishedTops[column(x, z)] ?: return Resolved(revision, block, null, false, 15)
        if (height >= top) return Resolved(revision, block, null, false, 15)
        sky.published[key(x, height, z)]?.let { return Resolved(revision, block, it, false, 0) }
        for (above in height + 1 until top) {
            val layer = sky.published[key(x, above, z)] ?: continue
            return Resolved(revision, block, layer, true, 0)
        }
        return Resolved(revision, block, null, false, 15)
    }

    operator fun get(position: InSectionPosition): LightLevel {
        val resolved = resolve()
        val block = resolved.block?.get(position.index) ?: 0
        val sky = resolved.sky?.get(if (resolved.row) position.index and 0xFF else position.index) ?: resolved.value
        return LightLevel(block, sky)
    }

    private class Resolved(val revision: Int, val block: LightLayer?, val sky: LightLayer?, val row: Boolean, val value: Int)
}
