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

package org.libreblock.data.world.environment

import org.junit.jupiter.api.Test
import org.libreblock.data.entities.entities.LightningBolt
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.biomes.BiomePrecipitation
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.weather.WorldWeather
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ParticleStatuses
import org.libreblock.util.math.LegacyRandom
import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WeatherTest {
    private val zero: (Double, Double) -> Float = { _, _ -> 0.0f }

    private fun biome(name: String, temperature: Float, precipitation: Boolean = true) = Biome(minecraft(name), temperature, 0.5f, hasPrecipitation = precipitation)

    @Test
    fun `levels are clamped and thunder is scaled by rain`() {
        val weather = WorldWeather.SUNNY.withRain(0.5f).withThunder(1.0f)
        assertEquals(0.5f, weather.thunderLevel)
        assertEquals(0.5f, WorldWeather.SUNNY.withRain(0.2f).withRain(0.5f).rain)
        assertEquals(1.0f, WorldWeather.SUNNY.withRain(2.0f).rain)
        assertEquals(0.0f, WorldWeather.SUNNY.withRain(-1.0f).rain)
    }

    @Test
    fun `biome precipitation`() {
        assertEquals(BiomePrecipitation.RAIN, Precipitation.at(biome("plains", 0.8f), 0, 63, 0, 63))
        assertEquals(BiomePrecipitation.SNOW, Precipitation.at(biome("snowy_plains", 0.0f), 0, 63, 0, 63))
        assertEquals(BiomePrecipitation.SNOW, Precipitation.at(biome("frozen_peaks", -0.7f), 0, 63, 0, 63))
        assertNull(Precipitation.at(biome("desert", 2.0f, false), 0, 63, 0, 63))
    }

    @Test
    fun `height temperature`() {
        val high = Precipitation.temperature(0.8f, false, 0, 1000, 0, 63, zero)
        assertEquals(-0.35f, high, 1.0e-6f)
        assertEquals(BiomePrecipitation.SNOW, Precipitation.of(high))
        val noise = Precipitation.temperature(0.8f, false, 0, 100, 0, 63) { _, _ -> 0.25f }
        assertEquals(0.7725f, noise, 1.0e-6f)
        assertEquals(BiomePrecipitation.RAIN, Precipitation.of(noise))
        val cold = Precipitation.temperature(0.0f, false, 0, 100, 0, 63) { _, _ -> -0.5f }
        assertEquals(-0.02f, cold, 1.0e-6f)
        assertEquals(BiomePrecipitation.SNOW, Precipitation.of(cold))
    }

    @Test
    fun `frozen temperature modifier`() {
        var read = false
        assertEquals(0.8f, Precipitation.frozen(0.8f, 0.1f, -0.2f) { read = true; 0.0f })
        assertFalse(read)
        assertEquals(0.2f, Precipitation.frozen(0.8f, -0.1f, 0.5f) { 0.5f })
        assertEquals(0.8f, Precipitation.frozen(0.8f, -0.1f, 0.5f) { 0.9f })
    }

    @Test
    fun `simplex gradient index wraps the permutation`() {
        val noise = SimplexNoise(LegacyRandom(1))
        noise.permutation[0] = 100
        noise.permutation[45] = 30
        assertEquals(6, noise.gradients(200, 255, 1, 0)[2])
    }

    @Test
    fun `frozen stack`() {
        assertEquals(0.42857145f, Precipitation.stack(1.0f, 0.5f, 0.25f))
    }

    @Test
    fun `columns are visited with x fastest`() {
        assertEquals(listOf(-3 to -3, -2 to -3, -1 to -3, 0 to -3), WeatherSheets.columns(3).take(4))
    }

    @Test
    fun `column alpha at the camera`() {
        assertEquals(0.5f, WeatherSheets.alpha(WeatherSheets.RAIN_ALPHA, 0.0, 10, 0.5f))
        assertEquals(0.4f, WeatherSheets.alpha(WeatherSheets.SNOW_ALPHA, 0.0, 10, 0.5f))
        val (x, z) = WeatherSheets.halfWidths(0, 0)
        assertTrue(x.isNaN() && z.isNaN())
    }

    @Test
    fun `rain column vertex color`() {
        assertEquals(0.995f, WeatherSheets.alpha(WeatherSheets.RAIN_ALPHA, 1.0, 10, 1.0f))
        val (x, z) = WeatherSheets.halfWidths(1, 0)
        assertEquals(0.0f, x + 0.0f)
        assertEquals(0.5f, z)
        val texel = floatArrayOf(71 / 255.0f, 71 / 255.0f, 129 / 255.0f)
        val color = WeatherSheets.light(0, 15) { block, sky -> if (block == 0 && sky == 15) texel else floatArrayOf(1.0f, 1.0f, 1.0f) }
        assertEquals(71 / 255.0f, color[0], 1.0e-6f)
        assertEquals(129 / 255.0f, color[2], 1.0e-6f)
    }

    @Test
    fun `filtered light sample`() {
        val block = 3
        assertEquals(block, WeatherSheets.snowLight(0))
        assertEquals(15, WeatherSheets.snowLight(15))
        val snow = WeatherSheets.light(WeatherSheets.snowLight(0), WeatherSheets.snowLight(15)) { b, s -> floatArrayOf(if (b == 3 && s == 15) 1.0f else 0.0f, if (b == 4 && s == 15) 1.0f else 0.0f, 0.0f) }
        assertEquals(252 / 255.0f, snow[0], 1.0e-6f)
        assertEquals(3 / 255.0f, snow[1], 1.0e-6f)
        val rain = WeatherSheets.light(8, 15) { b, s -> floatArrayOf(if (b == 8 && s == 15) 1.0f else 0.0f, if (b == 9 && s == 15) 1.0f else 0.0f, 0.0f) }
        assertEquals(247 / 255.0f, rain[0], 1.0e-6f)
        assertEquals(8 / 255.0f, rain[1], 1.0e-6f)
    }

    @Test
    fun `texture coordinates and offsets`() {
        assertEquals(1.0f to 2.0f, WeatherSheets.v(4, 8, 0.0f))
        assertEquals(0.0f, WeatherSheets.rainOffset(0, 0, 0, 0.0f, 3.0f) + 0.0f)
        assertEquals(-0.09375f, WeatherSheets.rainOffset(0, 0, 1, 0.0f, 3.0f))
    }

    @Test
    fun `rain splash attempts`() {
        assertEquals(24, RainSplash.attempts(0.5f, 10, ParticleStatuses.ALL))
        assertEquals(12, RainSplash.attempts(0.5f, 10, ParticleStatuses.DECREASED))
        assertEquals(15, RainSplash.attempts(0.4f, 10, ParticleStatuses.ALL))
        assertEquals(7, RainSplash.attempts(0.4f, 10, ParticleStatuses.DECREASED))
    }

    @Test
    fun `rain sound test and placement`() {
        assertEquals(true to 0, RainSplash.sound(1, 0))
        assertEquals(false to 2, RainSplash.sound(1, 1))
        assertEquals(false to 1, RainSplash.sound(0, 0))
        assertFalse(RainSplash.above(65, 64, 70))
        assertTrue(RainSplash.above(66, 64, 70))
        assertFalse(RainSplash.above(66, 64, 64))
    }

    private fun flashes(additional: Int, restart: Int, floats: FloatArray = floatArrayOf(0.5f, 0.5f)): LightningBolt.Flashes {
        var float = 0
        return LightningBolt.Flashes({ 7L }, { bound -> if (bound == 3) additional - 1 else restart }, { floats[float++] })
    }

    @Test
    fun `lightning restart sequence`() {
        val bolt = flashes(1, 0)
        val sounds = ArrayList<Pair<Float, Float>>()
        val set = (0 until 6).map { bolt.tick(false) { a, b -> sounds += a to b } }
        assertEquals(listOf(true, true, true, true, false, false), set)
        assertTrue(bolt.removed)
        assertEquals(listOf(0.9f to 0.6f), sounds.map { (a, b) -> Math.round(a * 1000) / 1000.0f to Math.round(b * 1000) / 1000.0f })
    }

    @Test
    fun `lightning with three restarts`() {
        val bolt = flashes(3, 0)
        var flashes = 1
        var previous = false
        while (!bolt.removed) {
            val additional = bolt.additional
            previous = bolt.tick(false) { _, _ -> }
            if (bolt.additional < additional) flashes++
        }
        assertFalse(previous)
        assertEquals(4, flashes)
    }

    @Test
    fun `restarted flash sets the counter on the life 1 tick`() {
        val bolt = flashes(1, 9)
        repeat(3) { bolt.tick(false) { _, _ -> } }
        assertEquals(-1, bolt.life)
        val results = ArrayList<Boolean>()
        // restart is due when life < -9: life goes -2 .. -10
        while (bolt.life != 1) results += bolt.tick(false) { _, _ -> }
        assertTrue(results.last())
        assertTrue(bolt.tick(false) { _, _ -> })
        assertEquals(0, bolt.life)
    }

    @Test
    fun `silent bolt plays nothing`() {
        val bolt = flashes(1, 0, floatArrayOf())
        assertTrue(bolt.tick(true) { _, _ -> error("sound") })
        assertEquals(1, bolt.life)
    }

    @Test
    fun `boss darkening stays while the tick rate is frozen`() {
        val boss = BossDarkening()
        repeat(10) { boss.tick(true, true) }
        assertEquals(0.5f, boss.amount, 1.0e-6f)
        val previous = boss.previous
        boss.tick(false, true)
        assertEquals(previous, boss.previous)
        assertEquals(0.5f, boss.amount, 1.0e-6f)
        boss.tick(true, false)
        assertEquals(0.4875f, boss.amount, 1.0e-6f)
    }

    @Test
    fun `an attribute the weather does not change costs no memory`() {
        val threads = ManagementFactory.getThreadMXBean() as ThreadMXBean
        fun allocated(): Long {
            val before = threads.currentThreadAllocatedBytes
            repeat(1000) { WeatherLayers.weather(EnvironmentAttributes.AMBIENT_PARTICLES, emptyList(), 0.0f, 0.0f) }
            return (threads.currentThreadAllocatedBytes - before) / 1000
        }
        allocated()
        val bytes = allocated()
        assertTrue(bytes < 16, "$bytes bytes per evaluation")
    }
}
