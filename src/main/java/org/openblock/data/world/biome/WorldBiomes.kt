/*
 * OpenBlock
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

package org.openblock.data.world.biome

import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.ObserverOwner
import org.openblock.data.registries.biomes.Biome
import org.openblock.data.world.World
import org.openblock.data.world.biome.accessor.BiomeAccessor
import org.openblock.data.world.biome.accessor.SourceBiomeAccessor
import org.openblock.data.world.biome.accessor.noise.NoiseBiomeAccessor
import org.openblock.data.world.biome.accessor.noise.VoronoiBiomeAccessor
import org.openblock.data.world.positions.BlockPosition
import org.openblock.protocol.protocol.ProtocolVersions.V_19W36A

class WorldBiomes(val world: World) : ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    var accessor: BiomeAccessor = SourceBiomeAccessor
        set(value) {
            field = value
            resetCache()
        }

    operator fun get(position: BlockPosition): Biome? {
        val chunk = world.chunks[position.chunkPosition] ?: return null
        val inChunk = position.inChunkPosition
        return accessor.get(chunk, inChunk)
    }

    fun updateNoise(seed: Long) {
        val session = world.session
        val fast = session.profiles.rendering.performance.fastBiomeNoise

        this.accessor = when {
            session.version < V_19W36A -> SourceBiomeAccessor
            fast -> SourceBiomeAccessor
            else -> VoronoiBiomeAccessor(world, seed)
        }
    }

    fun init() {
        world.session.profiles.rendering.performance::fastBiomeNoise.observe(this) {
            updateNoise(this.accessor.nullCast<NoiseBiomeAccessor>()?.seed ?: 0L)
        }
    }

    fun resetCache() = world.lock.locked {
        world.chunks.forEach { chunk ->
            chunk.sections.forEach { section ->
                section.biomes.clear()
            }
        }
    }
}
