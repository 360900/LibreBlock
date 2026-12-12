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

package org.libreblock.data.world.time

import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.environment.DimensionEnvironment
import org.libreblock.data.world.environment.Environment
import org.libreblock.data.world.environment.EnvironmentAttribute
import org.libreblock.data.world.environment.EnvironmentInput
import org.libreblock.data.world.weather.WorldWeather
import org.libreblock.gui.rendering.chunk.breaking.BlockBreakRenderer
import org.libreblock.protocol.network.session.play.tick.TickTimer
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.libreblock.data.world.environment.EnvironmentAttributes as A

/** Test vectors of world/time-weather-sync. */
class TimeWeatherSyncTest {
    private val overworld = minecraft("overworld")
    private val end = minecraft("the_end")

    private fun assertClock(total: Long, partial: Float, rate: Float, clock: WorldClock) {
        assertEquals(total, clock.total)
        assertEquals(partial, clock.partial)
        assertEquals(rate, clock.rate)
    }

    private fun manager(last: Long, vararg clocks: Pair<String, WorldClock>) = ClockManager().apply {
        advance(last)
        for ((name, clock) in clocks) this[minecraft(name)].set(clock.total, clock.partial, clock.rate)
    }

    @Test
    fun `lazily created clock ticks once`() {
        val clocks = ClockManager()
        assertClock(0L, 0.0f, 1.0f, clocks[overworld])
        clocks.advance(1L)
        assertClock(1L, 0.0f, 1.0f, clocks[overworld])
        assertEquals(1L, clocks.last)
        assertFalse(clocks[overworld].paused)
    }

    @Test
    fun `fractional rate carries the remainder`() {
        val clocks = manager(10L, "overworld" to WorldClock(100L, 0.5f, 0.25f))
        clocks.advance(11L)
        assertClock(100L, 0.75f, 0.25f, clocks[overworld])
        clocks.advance(12L)
        assertClock(101L, 0.0f, 0.25f, clocks[overworld])
    }

    @Test
    fun `paused clock`() {
        val clocks = manager(20L, "overworld" to WorldClock(500L, 0.0f, 0.0f))
        for (age in 21L..25L) clocks.advance(age)
        assertClock(500L, 0.0f, 0.0f, clocks[overworld])
        assertTrue(clocks[overworld].paused)
        assertTrue(WorldClock(rate = -0.0f).paused)
    }

    @Test
    fun `paused clock carries an out of range remainder`() {
        val clocks = manager(20L, "overworld" to WorldClock(500L, 1.5f, 0.0f))
        clocks.advance(21L)
        assertClock(501L, 0.5f, 0.0f, clocks[overworld])
        assertTrue(clocks[overworld].paused)
    }

    @Test
    fun `negative rate moves backwards`() {
        val clocks = manager(0L, "overworld" to WorldClock(10L, 0.25f, -0.5f))
        clocks.advance(1L)
        assertClock(9L, 0.75f, -0.5f, clocks[overworld])
    }

    @Test
    fun `set time advances omitted clocks and overwrites listed ones`() {
        val clocks = manager(100L, "overworld" to WorldClock(0L, 0.0f, 1.0f), "the_end" to WorldClock(10L, 0.0f, 1.0f))
        clocks.advance(120L)
        clocks[overworld].set(6000L, 0.0f, 1.0f)
        assertClock(6000L, 0.0f, 1.0f, clocks[overworld])
        assertClock(30L, 0.0f, 1.0f, clocks[end])
        assertEquals(120L, clocks.last)
    }

    @Test
    fun `whole ticks saturate at 32 bits`() {
        val clocks = manager(0L, "overworld" to WorldClock(0L, 0.0f, 1.0f))
        clocks.advance(2147483649L)
        assertClock(2147483647L, 2.0f, 1.0f, clocks[overworld])
        val nan = WorldClock(5L, Float.NaN, 1.0f).apply { advance(1L) }
        assertEquals(5L, nan.total)
        assertTrue(nan.partial.isNaN())
    }

    private fun <T : Any> sample(attribute: EnvironmentAttribute<T>, clock: Long): T {
        val dimension = DimensionEnvironment.SHIPPED[DimensionEnvironment.OVERWORLD]!!
        return Environment.evaluate(attribute, EnvironmentInput(dimension, dimension.identifier, clock = clock), null)
    }

    @Test
    fun `day timeline angles and debug day`() {
        assertEquals(0.0f, sample(A.SUN_ANGLE, 6000L))
        assertEquals(180.0f, sample(A.MOON_ANGLE, 6000L))
        assertEquals(0.0f, sample(A.STAR_ANGLE, 6000L))
        assertEquals(0, WorldTime(clock = 6000L).day)
        assertEquals(180.0f, sample(A.SUN_ANGLE, 18000L))
        assertEquals(360.0f, sample(A.MOON_ANGLE, 18000L))
        assertEquals(180.0f, sample(A.STAR_ANGLE, 18000L))
    }

    @Test
    fun `negative clock wraps the timelines`() {
        assertEquals(23999, WorldTime(clock = -1L).time)
        assertEquals(sample(A.SUN_ANGLE, 23999L), sample(A.SUN_ANGLE, -1L))
        assertEquals(MoonPhases.WAXING_GIBBOUS, sample(A.MOON_PHASE, -1L))
        assertEquals(MoonPhases.WAXING_GIBBOUS, WorldTime(clock = -1L).moonPhase)
        assertEquals(0, WorldTime(clock = -1L).day)
        assertEquals(MoonPhases.WAXING_GIBBOUS, sample(A.MOON_PHASE, -24000L))
        assertEquals(MoonPhases.WAXING_GIBBOUS, WorldTime(clock = -24000L).moonPhase)
        assertEquals(-1, WorldTime(clock = -24000L).day)
    }

    private fun ticking(rate: Float, frozen: Boolean = false) = TickRateManager().apply { state(rate, frozen) }

    private fun target(ticks: TickRateManager) = TickTimer.target(true, ticks.runningNormally, ticks.millisPerTick)

    @Test
    fun `tick rate state`() {
        val slowest = ticking(0.5f)
        assertEquals(1.0f, slowest.rate)
        assertEquals(1000000000L, slowest.nanosPerTick)
        assertEquals(1000.0f, slowest.millisPerTick)
        assertEquals(1000.0f, target(slowest))
        assertEquals(1.0f, slowest.relativeSpeed)

        val slow = ticking(10.0f)
        assertEquals(10.0f, slow.rate)
        assertEquals(100000000L, slow.nanosPerTick)
        assertEquals(100.0f, slow.millisPerTick)
        assertEquals(100.0f, target(slow))
        assertEquals(1.0f, slow.relativeSpeed)

        val fast = ticking(30.0f)
        assertEquals(30.0f, fast.rate)
        assertEquals(33333333L, fast.nanosPerTick)
        assertEquals(33.333332f, fast.millisPerTick)
        assertEquals(50.0f, target(fast))
        assertEquals(1.5f, fast.relativeSpeed)
    }

    @Test
    fun `non finite tick rates`() {
        val nan = ticking(Float.NaN)
        assertEquals(0L, nan.nanosPerTick)
        assertEquals(0.0f, nan.millisPerTick)
        assertEquals(1.0f, nan.relativeSpeed)
        assertEquals(50.0f, target(nan))
        val infinite = ticking(Float.POSITIVE_INFINITY)
        assertEquals(0L, infinite.nanosPerTick)
        assertEquals(Float.POSITIVE_INFINITY, infinite.relativeSpeed)
        assertEquals(50.0f, target(infinite))
        assertEquals(1000000000L, ticking(Float.NEGATIVE_INFINITY).nanosPerTick)
    }

    @Test
    fun `frozen target interval`() {
        val ticks = ticking(10.0f, frozen = true)
        ticks.tick()
        assertFalse(ticks.runningNormally)
        assertEquals(50.0f, target(ticks))
        assertEquals(50.0f, TickTimer.target(false, true, 100.0f))
    }

    @Test
    fun `stepping while frozen`() {
        val ticks = ticking(20.0f, frozen = true)
        ticks.tick()
        assertFalse(ticks.runningNormally)
        ticks.step(2)
        ticks.tick()
        assertTrue(ticks.runningNormally)
        assertEquals(1, ticks.steps)
        ticks.tick()
        assertTrue(ticks.runningNormally)
        assertEquals(0, ticks.steps)
        assertFalse(ticks.stepping)
        ticks.tick()
        assertFalse(ticks.runningNormally)
        assertEquals(0, ticks.steps)
    }

    @Test
    fun `steps count down while unfrozen`() {
        val ticks = ticking(20.0f)
        ticks.step(5)
        ticks.tick()
        ticks.tick()
        ticks.state(20.0f, true)
        for (i in 0 until 3) {
            ticks.tick()
            assertTrue(ticks.runningNormally)
        }
        ticks.tick()
        assertFalse(ticks.runningNormally)

        val negative = ticking(20.0f, frozen = true).apply { step(-3) }
        negative.tick()
        assertFalse(negative.runningNormally)
        assertEquals(-3, negative.steps)
    }

    @Test
    fun `timer runs ticks at the target interval`() {
        val timer = TickTimer()
        assertEquals(10, timer.advance(1000L, 100.0f))
        assertEquals(0, timer.advance(1050L, 100.0f))
        assertEquals(1, timer.advance(1100L, 100.0f))
        assertEquals(0.0f, timer.residual)
        assertEquals(2, timer.advance(1225L, 50.0f))
        assertEquals(0.5f, timer.residual)
    }

    @Test
    fun `freeze entry partial ticks lag one frame`() {
        val timer = TickTimer()
        timer.advance(0L, 100.0f)
        timer.advance(25L, 100.0f)
        assertEquals(0.25f, timer.world(25L))
        assertEquals(0.25f, timer.entity(true, 25L))
        assertEquals(1.0f, timer.camera(true, 25L))
        timer.frozen = true
        timer.advance(40L, 100.0f)
        assertEquals(0.4f, timer.unfrozen(40L), 1.0e-6f)
        assertEquals(1.0f, timer.world(40L))
        assertEquals(1.0f, timer.entity(true, 40L))
        assertEquals(1.0f, timer.camera(true, 40L))
        assertEquals(0.4f, timer.entity(false, 40L), 1.0e-6f)
    }

    @Test
    fun `global shader time uses the signed remainder`() {
        assertEquals(0.5f / 24000.0f, WorldTime.shaderTime(-24000L, 0.5f))
        assertEquals(-0.5f / 24000.0f, WorldTime.shaderTime(-1L, 0.5f))
        assertEquals(0.0f, WorldTime.shaderTime(-1L, 1.0f))
    }

    @Test
    fun `block breaking cracks expire on world age`() {
        assertFalse(BlockBreakRenderer.expired(420L, 20L))
        assertTrue(BlockBreakRenderer.expired(440L, 20L))
        assertFalse(BlockBreakRenderer.expired(441L, 20L))
        assertTrue(BlockBreakRenderer.expired(-20L, -440L))
    }

    @Test
    fun `rain events`() {
        val raining = WorldWeather.SUNNY.withRain(1.0f)
        assertEquals(1.0f, raining.rain(0.5f))
        val stopped = raining.withRain(0.0f)
        assertEquals(0.0f, stopped.rain(0.5f))
    }

    @Test
    fun `thunder is scaled by rain at any partial tick`() {
        val thunder = WorldWeather.SUNNY.withThunder(0.8f)
        assertEquals(0.0f, thunder.thunder(0.3f))
        assertEquals(0.8f, thunder.thunder)
        val rain = thunder.withRain(0.5f)
        for (partial in floatArrayOf(0.0f, 0.5f, 1.0f, 7.0f, -3.0f)) {
            assertEquals(0.5f, rain.rain(partial))
            assertEquals(0.4f, rain.thunder(partial))
        }
        assertEquals(0.8f, rain.withRain(0.0f).withRain(1.0f).thunder(1.0f))
    }

    @Test
    fun `levels are clamped and keep not a number`() {
        assertEquals(0.0f, WorldWeather.SUNNY.withRain(Float.NEGATIVE_INFINITY).rain)
        assertEquals(1.0f, WorldWeather.SUNNY.withRain(Float.POSITIVE_INFINITY).rain)
        val nan = WorldWeather.SUNNY.withRain(Float.NaN)
        assertTrue(nan.rain.isNaN())
        assertTrue(nan.previousRain.isNaN())
        assertFalse(nan.rain(1.0f).toDouble() > 0.2)
    }

    @Test
    fun `weather thresholds compare widened floats`() {
        assertTrue(WorldWeather.SUNNY.withRain(0.2f).rain(1.0f).toDouble() > 0.2)
        val rain = WorldWeather.SUNNY.withRain(1.0f)
        assertFalse(rain.withThunder(0.9f).thunder(1.0f).toDouble() > 0.9)
        assertTrue(rain.withThunder(0.90000004f).thunder(1.0f).toDouble() > 0.9)
        assertEquals(15099495.0f / 16777216.0f, 0.90000004f)
    }
}
