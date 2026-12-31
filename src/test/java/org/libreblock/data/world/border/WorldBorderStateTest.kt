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
import org.libreblock.gui.rendering.chunk.border.world.WorldBorderWall
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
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

    private val infinite = Double.POSITIVE_INFINITY

    private fun WorldBorder.edges() = listOf(minX(), maxX(), minZ(), maxZ())
    private fun WorldBorder.strength(x: Double) = HudSpec.borderStrength(getDistanceTo(x, 0.0), warningDistance())
    private val limits = listOf(-29999984.0, 29999984.0, -29999984.0, 29999984.0)
    private val fifty = listOf(-50.0, 50.0, -50.0, 50.0)

    private fun WorldBorder.assertUndefined() {
        assertTrue(edges().all { it.isNaN() }, "${edges()}")
        assertFalse(isInside(0.0, 0.0))
        assertFalse(isInside(BlockPosition(0, 0, 0)))
        assertFalse(isClose(0.0, 0.0, AABB(-0.3, 0.0, -0.3, 0.3, 1.8, 0.3)))
        assertEquals(0.0f, strength(0.0))
        shape
    }

    @Test
    fun `an endless size is a large border without a warning tint`() {
        val border = WorldBorder().apply { setSize(infinite) }
        assertEquals(limits, border.edges())
        assertTrue(border.isInside(0.0, 0.0))
        assertEquals(0.0f, border.strength(29999983.0))
        assertEquals(0.0f, border.strength(3.0E7))
        border.lerpSize(infinite, infinite, 20L)
        assertIs<StaticBorderArea>(border.area)
        assertEquals(limits, border.edges())
    }

    @Test
    fun `a size of minus infinity fails`() {
        assertFailsWith<IllegalArgumentException> { WorldBorder().setSize(-infinite) }
        assertFailsWith<IllegalArgumentException> { WorldBorder().lerpSize(-infinite, -infinite, 5L) }
        assertFailsWith<IllegalArgumentException> { WorldBorder().initialize(Vec2d.EMPTY, 5.0, -infinite, 0L, 29999984, 5, 15) }
        val border = WorldBorder().apply { lerpSize(100.0, -infinite, 1L) }
        border.assertUndefined()
        assertFailsWith<IllegalArgumentException> { border.tick() }
    }

    @Test
    fun `edges are undefined while a size resizes from or to infinity`() {
        for ((from, to, end) in listOf(Triple(infinite, 100.0, fifty), Triple(-infinite, 100.0, fifty), Triple(100.0, infinite, limits), Triple(-infinite, infinite, limits))) {
            for ((duration, ticks) in listOf(4L to 4, 1L to 1, 0L to 1, -1L to 1, Long.MIN_VALUE to 1)) {
                val border = WorldBorder().apply { lerpSize(from, to, duration) }
                repeat(if (duration == 0L && to == 100.0) 0 else ticks) {
                    border.assertUndefined()
                    border.tick()
                }
                assertEquals(end, border.edges(), "$from to $to in $duration")
            }
        }
    }

    @Test
    fun `initialize without a duration ignores the old size`() {
        for (duration in listOf(0L, -5L)) {
            val border = WorldBorder().apply { initialize(Vec2d.EMPTY, infinite, 100.0, duration, 29999984, 5, 15) }
            assertIs<StaticBorderArea>(border.area)
            assertEquals(fifty, border.edges())
        }
    }

    @Test
    fun `an endless centre leaves no width on its axis`() {
        for ((center, edge) in listOf(infinite to 29999984.0, -infinite to -29999984.0)) {
            val border = WorldBorder().apply { setSize(100.0); this.center = Vec2d(center, 0.0) }
            assertEquals(listOf(edge, edge, -50.0, 50.0), border.edges())
            assertFalse(border.isInside(0.0, 0.0))
            assertFalse(border.isInside(edge, 0.0))
            assertEquals(1.0f, border.strength(0.0))
            assertFalse(border.isClose(0.0, 0.0, AABB(-0.3, 0.0, -0.3, 0.3, 1.8, 0.3)))
            assertEquals(0.0f, WorldBorderWall.alpha(border, 0.0, 0.0, 192.0, 0.0f))
        }
    }

    @Test
    fun `an endless centre and size leave one undefined edge`() {
        val box = AABB(-0.3, 0.0, -0.3, 0.3, 1.8, 0.3)
        for ((center, lower) in listOf(infinite to true, -infinite to false)) {
            val border = WorldBorder().apply { setSize(infinite); this.center = Vec2d(center, 0.0) }
            assertEquals(lower, border.minX().isNaN())
            assertEquals(!lower, border.maxX().isNaN())
            assertFalse(border.isInside(0.0, 0.0))
            assertFalse(border.isClose(0.0, 0.0, box))
            assertEquals(0.0f, border.strength(0.0))

            assertFailsWith<IllegalArgumentException> { WorldBorder().apply { this.center = Vec2d(center, 0.0); setSize(-infinite) } }
            val both = WorldBorder().apply { this.center = Vec2d(center, center); setSize(-infinite) }
            assertEquals(!lower, both.minX().isNaN())
            assertEquals(lower, both.maxX().isNaN())
            assertFalse(both.isInside(0.0, 0.0))
        }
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
