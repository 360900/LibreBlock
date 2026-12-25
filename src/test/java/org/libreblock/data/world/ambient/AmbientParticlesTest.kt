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
import org.junit.jupiter.api.Test
import org.libreblock.data.world.environment.AttributeModifier
import org.libreblock.data.world.environment.DimensionEnvironment
import org.libreblock.data.world.environment.Environment
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.data.world.environment.EnvironmentInput
import org.libreblock.data.world.positions.BlockPosition
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AmbientParticlesTest {
    private fun biome(type: String) = AttributeModifier.parseMap(mapOf("minecraft:visual/ambient_particles" to listOf(mapOf("particle" to mapOf("type" to "minecraft:$type"), "probability" to 0.5))))

    @Test
    fun `each biome is evaluated once and gives what its positions give`() {
        val ash = biome("ash")
        val spore = biome("crimson_spore")
        val dimension = DimensionEnvironment.SHIPPED[DimensionEnvironment.OVERWORLD]!!
        assertTrue(dimension.timelines.isNotEmpty())
        var clocks = 0
        val input = EnvironmentInput(dimension, dimension.identifier, true, { x, _, _ -> if (x < 0) null else if (x % 2 == 0) ash else spore }, ash.keys, clocks = { clocks++; 6000L })

        val particles = AmbientParticles(input)
        val found = List(300) { particles[BlockPosition(it - 100, 64, it)] }
        assertEquals(3 * dimension.timelines.size, clocks)
        assertEquals(List(300) { Environment.evaluate(EnvironmentAttributes.AMBIENT_PARTICLES, input, Vec3d(it - 100.0, 64.0, it.toDouble())) }, found)
        assertEquals(3, found.toSet().size)
    }
}
