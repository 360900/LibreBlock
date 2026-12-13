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

package org.libreblock.gui.rendering.chunk.mesher.light

import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.dimension.CardinalLight
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.models.block.element.FaceBaker
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.annotations.Test

/** Flat and smooth lighting of a full stone block at the origin (rendering/terrain rules 46 to 58) */
@Test(groups = ["mesher"], dependsOnGroups = ["block"])
class TerrainLightingTest {
    private val stone by lazy { IT.REGISTRIES.block[minecraft("stone")]!!.states.default }
    private val glowstone by lazy { IT.REGISTRIES.block[minecraft("glowstone")]!!.states.default }

    private class Access(val states: Map<BlockPosition, BlockState>) : TerrainLightAccess {
        override fun state(x: Int, y: Int, z: Int) = states[BlockPosition(x, y, z)]
        override fun light(x: Int, y: Int, z: Int) = if (state(x, y, z) == null) 0xF0 else 0x00
    }

    private fun lighting(stones: List<BlockPosition> = emptyList(), smooth: Boolean = true, state: BlockState = stone): TerrainLighting {
        val states = (stones + BlockPosition(0, 0, 0)).associateWith { stone }.toMutableMap()
        states[BlockPosition(0, 0, 0)] = state
        val lighting = TerrainLighting(Access(states), CardinalLight.DEFAULT)
        lighting.begin(state, BlockPosition(0, 0, 0), smooth)
        return lighting
    }

    private fun TerrainLighting.face(direction: Directions, emission: Int = 0): TerrainLighting {
        light(FaceBaker.corners(direction, floatArrayOf(0.0f, 0.0f, 0.0f), floatArrayOf(1.0f, 1.0f, 1.0f)), direction, null, direction, emission)
        return this
    }

    fun `open up face`() {
        val lighting = lighting().face(Directions.UP)
        assertEquals(lighting.brightness.toList(), listOf(255, 255, 255, 255))
        assertEquals(lighting.light.toList(), List(4) { 240 shl 16 })
    }

    fun `open north face`() {
        assertEquals(lighting().face(Directions.NORTH).brightness.toList(), listOf(204, 204, 204, 204))
    }

    fun `flat faces`() {
        for ((direction, expected) in mapOf(Directions.DOWN to 127, Directions.UP to 255, Directions.NORTH to 204, Directions.WEST to 153)) {
            assertEquals(lighting(smooth = false).face(direction).brightness.toList(), List(4) { expected })
        }
    }

    fun `one occluding side`() {
        // corners 0 north-west, 1 south-west, 2 south-east, 3 north-east
        assertEquals(lighting(listOf(BlockPosition(1, 1, 0))).face(Directions.UP).brightness.toList(), listOf(255, 255, 204, 204))
    }

    fun `two occluding sides`() {
        assertEquals(lighting(listOf(BlockPosition(1, 1, 0), BlockPosition(0, 1, -1))).face(Directions.UP).brightness.toList(), listOf(204, 255, 204, 153))
    }

    fun `blocked diagonal copies the first side`() {
        val lighting = lighting(listOf(BlockPosition(1, 1, 0), BlockPosition(0, 1, -1), BlockPosition(1, 2, 0), BlockPosition(0, 2, -1))).face(Directions.UP)
        assertEquals(lighting.brightness[3], 102)
    }

    fun `element light emission`() {
        val lighting = lighting(listOf(BlockPosition(1, 1, 0), BlockPosition(0, 1, -1))).face(Directions.UP, 15)
        assertEquals(lighting.light.toList(), List(4) { 240 or (240 shl 16) })
    }

    fun `snow shades only at eight layers`() {
        val snow = IT.REGISTRIES.block[minecraft("snow")]!!.states
        for (round in 0 until 2) {
            assertEquals(TerrainLightUtil.shade(snow.withProperties(BlockProperties.SNOW_LAYERS to 8)), TerrainLightUtil.FULL_SHADE)
            assertEquals(TerrainLightUtil.shade(snow.withProperties(BlockProperties.SNOW_LAYERS to 1)), TerrainLightUtil.NO_SHADE)
        }
    }

    fun `light emitting states are flat`() {
        assertFalse(lighting(state = glowstone).smooth)
    }
}
