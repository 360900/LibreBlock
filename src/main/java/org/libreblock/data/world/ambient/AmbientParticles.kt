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

package org.libreblock.data.world.ambient

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.world.environment.AmbientParticleEntry
import org.libreblock.data.world.environment.AttributeMap
import org.libreblock.data.world.environment.Environment
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.data.world.environment.EnvironmentInput
import org.libreblock.data.world.positions.BlockPosition
import java.util.IdentityHashMap

/** The ambient particles of the visits of one tick: they only differ by biome, so each biome is evaluated once. */
class AmbientParticles(private val input: EnvironmentInput) {
    private val biomes = IdentityHashMap<AttributeMap, List<AmbientParticleEntry>>()
    private var none: List<AmbientParticleEntry>? = null

    operator fun get(position: BlockPosition): List<AmbientParticleEntry> {
        val biome = input.biomes?.invoke(position.x, position.y, position.z) ?: return none ?: evaluate(position).also { none = it }
        return biomes[biome] ?: evaluate(position).also { biomes[biome] = it }
    }

    private fun evaluate(position: BlockPosition) = Environment.evaluate(EnvironmentAttributes.AMBIENT_PARTICLES, input, Vec3d(position.x.toDouble(), position.y.toDouble(), position.z.toDouble()))
}
