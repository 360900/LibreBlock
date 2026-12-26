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

package org.libreblock.data.world.border

import de.bixilon.kmath.vec.vec2.d.Vec2d
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.border.area.DynamicBorderArea
import org.libreblock.data.world.border.area.StaticBorderArea
import org.libreblock.data.world.positions.BlockPosition
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class WorldBorderStateTest {

    @Test
    fun `defaults match spec`() {
        val border = WorldBorder()
        assertEquals(Vec2d.EMPTY, border.center)
        assertEquals(59999968.0, border.size)
        assertEquals(29999984, border.absoluteLimit)
        assertEquals(-29999984.0, border.minX())
        assertEquals(29999984.0, border.maxX())
        assertEquals(-29999984.0, border.minZ())
        assertEquals(29999984.0, border.maxZ())
        assertEquals(WorldBorderState.STATIC, border.state)
        assertEquals(0.0, border.lerpSpeed)
        assertEquals(59999968.0, border.lerpTarget)
        assertEquals(5, border.warningBlocks)
        assertEquals(15, border.warningTime)
    }

    @Test
    fun `lerp size steps per tick and uses partial tick`() {
        val border = WorldBorder()
        border.lerpSize(100.0, 80.0, 4L)
        assertIs<DynamicBorderArea>(border.area)
        assertEquals(WorldBorderState.SHRINKING, border.state)
        assertEquals(5.0, border.lerpSpeed)
        assertEquals(80.0, border.lerpTarget)
        assertEquals(100.0, border.area.previousSize)
        assertEquals(100.0, border.size)

        border.tick()
        assertEquals(100.0, border.area.previousSize)
        assertEquals(95.0, border.size)
        // partial 0.5 after tick 1 -> s = 97.5, edges ±48.75
        assertEquals(97.5, border.area.size(0.5f))
        assertEquals(-48.75, border.minX(0.5f))
        assertEquals(48.75, border.maxX(0.5f))
        // t = 0 uses previousSize = 100, edges ±50
        assertEquals(-50.0, border.minX())
        assertEquals(50.0, border.maxX())
        assertEquals(50.0, border.getDistanceTo(0.0, 0.0))

        border.tick()
        assertEquals(95.0, border.area.previousSize)
        assertEquals(90.0, border.size)

        border.tick()
        assertEquals(90.0, border.area.previousSize)
        assertEquals(85.0, border.size)

        border.tick()
        assertIs<StaticBorderArea>(border.area)
        assertEquals(80.0, border.size)
        assertEquals(WorldBorderState.STATIC, border.state)
        assertEquals(0.0, border.lerpSpeed)
    }

    @Test
    fun `lerp edge durations 1, equal, 0, negative`() {
        val border = WorldBorder()
        border.setSize(100.0)

        border.lerpSize(100.0, 120.0, 1L)
        assertEquals(100.0, border.size)
        assertEquals(WorldBorderState.GROWING, border.state)
        border.tick()
        assertIs<StaticBorderArea>(border.area)
        assertEquals(120.0, border.size)

        border.setSize(100.0)
        border.lerpSize(100.0, 100.0, 50L)
        assertIs<StaticBorderArea>(border.area)
        assertEquals(100.0, border.size)
        assertEquals(WorldBorderState.STATIC, border.state)

        border.setSize(100.0)
        border.lerpSize(100.0, 60.0, 0L)
        assertIs<DynamicBorderArea>(border.area)
        assertEquals(60.0, border.size)
        assertEquals(WorldBorderState.SHRINKING, border.state)
        assertEquals(Double.POSITIVE_INFINITY, border.lerpSpeed)
        border.tick()
        assertIs<StaticBorderArea>(border.area)
        assertEquals(60.0, border.size)

        border.setSize(100.0)
        border.lerpSize(100.0, 60.0, -5L)
        assertIs<DynamicBorderArea>(border.area)
        assertEquals(100.0, border.size)
        assertEquals(WorldBorderState.SHRINKING, border.state)
        assertEquals(-8.0, border.lerpSpeed)
        border.tick()
        assertIs<StaticBorderArea>(border.area)
        assertEquals(60.0, border.size)
    }

    @Test
    fun `initialize with zero duration sets static new size`() {
        val border = WorldBorder()
        border.initialize(Vec2d.EMPTY, 100.0, 200.0, 0L, 29999984, 5, 15)
        assertIs<StaticBorderArea>(border.area)
        assertEquals(200.0, border.size)
        assertEquals(-100.0, border.minX())
        assertEquals(100.0, border.maxX())
    }

    @Test
    fun `non-finite centers and sizes are kept and never close`() {
        val box = AABB(-0.3, 0.0, -0.3, 0.3, 1.8, 0.3)
        val values = doubleArrayOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)
        for (value in values) {
            val border = WorldBorder()
            border.setSize(20.0)
            border.center = Vec2d(value, 0.0)
            assertEquals(value, border.center.x)
            border.center = Vec2d(0.0, value)
            assertEquals(value, border.center.y)
            assertFalse(border.isClose(0.0, 0.0, box))
        }

        val border = WorldBorder()
        border.setSize(Double.NaN)
        assertEquals(Double.NaN, border.size)
        assertFalse(border.isClose(0.0, 0.0, box))
        assertFalse(border.isInside(0.0, 0.0))

        border.setSize(Double.POSITIVE_INFINITY)
        assertEquals(29999984.0, border.maxX())

        border.lerpSize(Double.NaN, 100.0, 1L)
        assertFalse(border.isClose(0.0, 0.0, box))
        border.shape
        border.tick()
        assertEquals(50.0, border.maxX())

        border.lerpSize(100.0, Double.NaN, 1L)
        border.tick()
        assertEquals(Double.NaN, border.size)
    }

    @Test
    fun `edges clamp asymmetrically near absolute limit`() {
        val border = WorldBorder()
        border.center = Vec2d(29999990.0, 0.0)
        border.setSize(100.0)
        border.absoluteLimit = 29999984
        assertEquals(29999940.0, border.minX())
        assertEquals(29999984.0, border.maxX())
    }

    @Test
    fun `inside tests and signed distance`() {
        val border = WorldBorder()
        border.setSize(20.0) // edges ±10

        assertTrue(border.isInside(BlockPosition(9, 64, -10)))
        assertFalse(border.isInside(BlockPosition(10, 64, 0)))

        assertTrue(border.isInside(AABB(9.5, 0.0, 0.0, 10.0, 1.0, 1.0)))
        assertFalse(border.isInside(AABB(9.5, 0.0, 0.0, 10.001, 1.0, 1.0)))

        assertEquals(3.0, border.getDistanceTo(7.0, 3.0))
        assertEquals(-2.0, border.getDistanceTo(12.0, 0.0))
    }

    @Test
    fun `invalid absolute limit and invalid shape bounds`() {
        val border = WorldBorder()
        assertThrows<IllegalArgumentException> {
            border.initialize(Vec2d.EMPTY, 100.0, 100.0, 0L, -1, 5, 15)
        }

        // Int.MIN_VALUE clamps every edge to -2147483648
        val minLimit = WorldBorder()
        minLimit.initialize(Vec2d.EMPTY, 100.0, 100.0, 0L, Int.MIN_VALUE, 5, 15)
        assertEquals(-2147483648.0, minLimit.minX())
        assertEquals(-2147483648.0, minLimit.maxX())
        assertEquals(-2147483648.0, minLimit.minZ())
        assertEquals(-2147483648.0, minLimit.maxZ())
        assertTrue(minLimit.shape.fillsAll)

        // Negative size with floor(minX) > ceil(maxX) fails on static extent
        assertThrows<IllegalArgumentException> {
            WorldBorder().setSize(-10.0)
        }

        // Moving extent defers failure to query or finalization
        val moving = WorldBorder()
        moving.lerpSize(10.0, -10.0, 1L)
        assertThrows<IllegalArgumentException> {
            moving.tick()
        }
    }

    @Test
    fun `reset restores all defaults`() {
        val border = WorldBorder()
        border.initialize(Vec2d(50.0, -30.0), 100.0, 50.0, 10L, 1000, 12, 30)
        border.reset()
        assertEquals(Vec2d.EMPTY, border.center)
        assertEquals(59999968.0, border.size)
        assertEquals(29999984, border.absoluteLimit)
        assertEquals(5, border.warningBlocks)
        assertEquals(15, border.warningTime)
        assertIs<StaticBorderArea>(border.area)
    }
}
