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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.Test
import org.libreblock.data.language.OwnText
import org.libreblock.data.world.environment.AttributeModifier.Override
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.time.MoonPhases
import org.libreblock.data.world.weather.WorldWeather
import org.libreblock.util.math.LegacyRandom
import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.libreblock.data.world.environment.EnvironmentAttributes as A

/** Test vectors of rendering/sky: attribute evaluation, sky colour, timelines and sky darkening. */
class EnvironmentTest {
    private val plains: AttributeMap = mapOf(A.SKY_COLOR to Override(EnvColor.rgb(0x78a7ff)))
    private val position = Vec3d(0.5, 64.0, 0.5)

    private fun input(time: Long = 6000, rain: Float = 0.0f, thunder: Float = 0.0f, flash: Boolean = false, dimension: DimensionEnvironment = DimensionEnvironment.SHIPPED[DimensionEnvironment.OVERWORLD]!!, biome: AttributeMap = plains, key: org.libreblock.data.registries.identified.ResourceLocation? = dimension.identifier) =
        EnvironmentInput(dimension, key, true, { _, _, _ -> biome }, biome.keys, time, rain, thunder * rain, flash)

    private fun <T : Any> eval(attribute: EnvironmentAttribute<T>, input: EnvironmentInput) = Environment.evaluate(attribute, input, position)

    private fun assertColor(expected: EnvColor, actual: EnvColor, delta: Float = 0.002f) {
        assertEquals(expected.r, actual.r, delta, "red of $actual")
        assertEquals(expected.g, actual.g, delta, "green of $actual")
        assertEquals(expected.b, actual.b, delta, "blue of $actual")
        assertEquals(expected.a, actual.a, delta, "alpha of $actual")
    }

    @Test
    fun `defaults without dimension, biome, timeline or weather`() {
        val input = EnvironmentInput(DimensionEnvironment(), null)
        assertEquals(0x000000, eval(A.SKY_COLOR, input).rgb())
        assertEquals(0x000000, eval(A.FOG_COLOR, input).rgb())
        assertEquals(EnvColor.TRANSPARENT, eval(A.CLOUD_COLOR, input))
        assertEquals(192.33f, eval(A.CLOUD_HEIGHT, input))
        assertEquals(0.0f, eval(A.SUN_ANGLE, input))
        assertEquals(0.0f, eval(A.MOON_ANGLE, input))
        assertEquals(0.0f, eval(A.STAR_ANGLE, input))
        assertEquals(0.0f, eval(A.STAR_BRIGHTNESS, input))
        assertEquals(false, eval(A.HAS_SKY_OCCLUDER, input))
        assertEquals(0.0f, eval(A.FOG_START, input))
        assertEquals(1024.0f, eval(A.FOG_END, input))
        assertEquals(512.0f, eval(A.SKY_FOG_END, input))
        assertEquals(2048.0f, eval(A.CLOUD_FOG_END, input))
        assertEquals(0x050533, eval(A.WATER_FOG_COLOR, input).rgb())
        assertEquals(-8.0f, eval(A.WATER_FOG_START, input))
        assertEquals(96.0f, eval(A.WATER_FOG_END, input))
    }

    @Test
    fun `overworld plains at noon`() {
        val input = input(6000)
        assertEquals(0x78a7ff, eval(A.SKY_COLOR, input).rgb())
        assertEquals(0xc0d8ff, eval(A.FOG_COLOR, input).rgb())
        assertEquals(0.0f, eval(A.SUN_ANGLE, input))
        assertEquals(180.0f, eval(A.MOON_ANGLE, input))
        assertEquals(0.0f, eval(A.STAR_ANGLE, input))
        assertEquals(0.0f, eval(A.STAR_BRIGHTNESS, input))
        val sunrise = eval(A.SUNRISE_SUNSET_COLOR, input)
        assertEquals(0xffe533, sunrise.rgb())
        assertEquals(0.0f, sunrise.a)
    }

    @Test
    fun `overworld plains at midnight`() {
        val input = input(18000)
        assertEquals(0x000000, eval(A.SKY_COLOR, input).rgb())
        assertColor(EnvColor.rgb(0xc0d8ff) * EnvColor.rgb(0x0f0f16), eval(A.FOG_COLOR, input), 0.0001f)
        assertEquals(180.0f, eval(A.SUN_ANGLE, input), 0.01f)
        assertEquals(360.0f, eval(A.MOON_ANGLE, input), 0.01f)
        assertEquals(180.0f, eval(A.STAR_ANGLE, input), 0.01f)
        assertEquals(0.5f, eval(A.STAR_BRIGHTNESS, input))
        assertEquals(MoonPhases.FULL_MOON, eval(A.MOON_PHASE, input))
    }

    @Test
    fun `angles and sky multiplier around the day`() {
        assertEquals(0.78436f, Timelines.ANGLE_EASING.ease(0.75f), 0.00002f)
        assertEquals(0.21564f, Timelines.ANGLE_EASING.ease(0.25f), 0.00002f)
        val dawn = input(0)
        assertEquals(0.92623f, eval(A.SKY_COLOR, dawn).b, 0.00002f)
        assertEquals(282.4f, eval(A.SUN_ANGLE, dawn), 0.05f)
        assertEquals(462.4f, eval(A.MOON_ANGLE, dawn), 0.05f)
        val dusk = input(12000)
        assertEquals(0.92623f, eval(A.SKY_COLOR, dusk).b, 0.00002f)
        assertEquals(0x6f9bec, eval(A.SKY_COLOR, dusk).rgb())
        assertEquals(77.6f, eval(A.SUN_ANGLE, dusk), 0.05f)
        assertEquals(257.6f, eval(A.MOON_ANGLE, dusk), 0.05f)
        val morning = input(3000)
        assertEquals(0x78a7ff, eval(A.SKY_COLOR, morning).rgb())
        assertEquals(325.4f, eval(A.SUN_ANGLE, morning), 0.05f)
        assertEquals(505.4f, eval(A.MOON_ANGLE, morning), 0.05f)
        assertEquals(325.4f, eval(A.STAR_ANGLE, morning), 0.05f)
        val afternoon = input(9000)
        assertEquals(0x78a7ff, eval(A.SKY_COLOR, afternoon).rgb())
        assertEquals(34.6f, eval(A.SUN_ANGLE, afternoon), 0.05f)
        assertEquals(214.6f, eval(A.MOON_ANGLE, afternoon), 0.05f)
        assertEquals(34.6f, eval(A.STAR_ANGLE, afternoon), 0.05f)
        assertEquals(0.0f, eval(A.STAR_BRIGHTNESS, afternoon))
    }

    @Test
    fun `moon phases follow the moon timeline`() {
        for ((index, phase) in MoonPhases.entries.withIndex()) {
            assertEquals(phase, eval(A.MOON_PHASE, input(index * 24000L + 6000)))
        }
        assertEquals(MoonPhases.FULL_MOON, eval(A.MOON_PHASE, input(192000L)))
        assertEquals(MoonPhases.WANING_GIBBOUS, eval(A.MOON_PHASE, input(24000L)))
    }

    @Test
    fun `two biome sources blend by weight`() {
        val a: AttributeMap = mapOf(A.SKY_COLOR to Override(EnvColor.rgb(0x6eb1ff)))
        val b: AttributeMap = mapOf(A.SKY_COLOR to Override(EnvColor.rgb(0x79a6ff)))
        val color = Environment.blend(A.SKY_COLOR, EnvColor.BLACK, linkedMapOf(a to 0.5f, b to 0.5f))
        assertColor(EnvColor(0.453f, 0.673f, 1.0f), color)
        assertEquals(0x74acff, color.rgb())
    }

    @Test
    fun `gaussian tap weights`() {
        val fractional = Environment.weights(0.25f)
        for ((index, expected) in floatArrayOf(0.75f, 3.25f, 5.5f, 4.5f, 1.75f, 0.25f).withIndex()) assertEquals(expected, fractional[index])
        val whole = Environment.weights(0.0f)
        for ((index, expected) in floatArrayOf(1.0f, 4.0f, 6.0f, 4.0f, 1.0f, 0.0f).withIndex()) assertEquals(expected, whole[index])
        val sources = Environment.sources(Vec3d(3.0, 2.0, 2.0)) { x, _, _ -> if (x < 4) plains else emptyMap() }
        assertEquals(4096.0f, sources.values.sum(), 0.01f)
    }

    @Test
    fun `weather layers apply only to the overworld`() {
        val caves = DimensionEnvironment.SHIPPED[DimensionEnvironment.OVERWORLD_CAVES]!!
        val input = input(6000, rain = 1.0f, dimension = caves)
        assertEquals(0x78a7ff, eval(A.SKY_COLOR, input).rgb())
        assertEquals(15.0f, eval(A.SKY_LIGHT_LEVEL, input))
        val end = input(6000, rain = 1.0f, dimension = DimensionEnvironment.SHIPPED[DimensionEnvironment.END]!!, biome = emptyMap())
        assertEquals(15.0f, eval(A.SKY_LIGHT_LEVEL, end))
        assertEquals(0.0f, eval(A.SKY_LIGHT_FACTOR, end))
        assertEquals(0.0f, eval(A.STAR_BRIGHTNESS, end))
        val keyed = input(6000, rain = 1.0f, key = DimensionEnvironment.END)
        assertEquals(15.0f, eval(A.SKY_LIGHT_LEVEL, keyed))
        val nonPositional: AttributeMap = mapOf(A.SKY_LIGHT_LEVEL to Override(1.0f))
        assertEquals(15.0f, eval(A.SKY_LIGHT_LEVEL, input(6000, biome = nonPositional)))
    }

    @Test
    fun `rain and thunder layers`() {
        assertColor(EnvColor(0.405f, 0.451f, 0.537f), eval(A.SKY_COLOR, input(6000, rain = 1.0f)))
        val half = input(6000, rain = 0.5f)
        assertEquals(13.28125f, eval(A.SKY_LIGHT_LEVEL, half))
        assertEquals(1, skyDarkening(eval(A.SKY_LIGHT_LEVEL, half)))
        assertColor(EnvColor(0.4376f, 0.5528f, 0.7685f), eval(A.SKY_COLOR, half))
        assertEquals(0.25f, eval(A.STAR_BRIGHTNESS, input(18000, rain = 0.5f)))
        assertEquals(0.09375f, eval(A.STAR_BRIGHTNESS, input(18000, rain = 1.0f, thunder = 0.25f)))
        assertColor(EnvColor(0.172f, 0.183f, 0.204f), eval(A.SKY_COLOR, input(6000, rain = 1.0f, thunder = 1.0f)))
    }

    @Test
    fun `lightning flash layer`() {
        val night = input(18000, flash = true)
        assertColor(EnvColor(0.176f, 0.176f, 0.22f), eval(A.SKY_COLOR, night), 0.0001f)
        assertEquals(1.0f, eval(A.SKY_LIGHT_FACTOR, night))
    }

    @Test
    fun `layers in order, each switched off alone`() {
        fun off(input: EnvironmentInput, attribute: EnvironmentAttribute<*>, vararg indices: Int) = EnvironmentInput(input.dimension, input.dimensionKey, input.hasSkyLight, input.biomes, input.supplied, input.clock, input.rain, input.thunder, input.flash, input.clocks, mapOf(attribute to indices.toSet()))
        val kinds = listOf(EnvironmentLayerKinds.BIOME, EnvironmentLayerKinds.TIMELINE, EnvironmentLayerKinds.TIME_BASED, EnvironmentLayerKinds.TIME_BASED, EnvironmentLayerKinds.TIME_BASED)
        val night = input(18000, rain = 1.0f, flash = true)
        val layers = Environment.layers(A.SKY_COLOR, night)
        assertEquals(kinds, layers.takeLast(5))
        assertEquals(layers, Environment.layers(A.SKY_COLOR, input(6000)))
        val first = layers.size - 5
        assertEquals(eval(A.SKY_COLOR, input(18000, flash = true)), eval(A.SKY_COLOR, off(night, A.SKY_COLOR, first + 2)))
        assertEquals(eval(A.SKY_COLOR, night), eval(A.SKY_COLOR, off(night, A.SKY_COLOR, first + 3)))
        assertEquals(eval(A.SKY_COLOR, input(18000, rain = 1.0f)), eval(A.SKY_COLOR, off(night, A.SKY_COLOR, first + 4)))
        assertEquals(0x78a7ff, eval(A.SKY_COLOR, off(input(18000), A.SKY_COLOR, first + 1)).rgb())
        assertEquals(0x000000, eval(A.SKY_COLOR, off(input(6000), A.SKY_COLOR, *layers.indices.toList().toIntArray())).rgb())
        assertEquals(eval(A.FOG_COLOR, night), eval(A.FOG_COLOR, off(night, A.SKY_COLOR, *layers.indices.toList().toIntArray())))

        val nether = input(6000, dimension = DimensionEnvironment.SHIPPED[DimensionEnvironment.NETHER]!!, biome = emptyMap())
        assertEquals(listOf(EnvironmentLayerKinds.CONSTANT), Environment.layers(A.FOG_START, nether))
        assertEquals(0.0f, eval(A.FOG_START, off(nether, A.FOG_START, 0)))
        assertEquals(listOf("Timeline", "Biome", "Constant", "Time-based", "Positional"), EnvironmentLayerKinds.entries.map { OwnText(it.key).english })
    }

    @Test
    fun `nether and end atmosphere`() {
        val nether = DimensionEnvironment.SHIPPED[DimensionEnvironment.NETHER]!!
        val wastes: AttributeMap = mapOf(A.FOG_COLOR to Override(EnvColor.rgb(0x330808)))
        val input = input(6000, dimension = nether, biome = wastes)
        assertEquals(SkyBox.NONE, nether.skybox)
        assertEquals(10.0f, eval(A.FOG_START, input))
        assertEquals(96.0f, eval(A.FOG_END, input))
        assertEquals(0x330808, eval(A.FOG_COLOR, input).rgb())
        assertEquals(0x7a7aff, eval(A.SKY_LIGHT_COLOR, input).rgb())
        assertEquals(0.0f, eval(A.SKY_LIGHT_FACTOR, input))
        assertEquals(EnvColor.TRANSPARENT, eval(A.CLOUD_COLOR, input))
        assertEquals(11, skyDarkening(eval(A.SKY_LIGHT_LEVEL, input)))

        val end = DimensionEnvironment.SHIPPED[DimensionEnvironment.END]!!
        val endInput = input(6000, dimension = end, biome = emptyMap())
        assertEquals(SkyBox.END, end.skybox)
        assertEquals(0x181318, eval(A.FOG_COLOR, endInput).rgb())
        assertEquals(0xac60cd, eval(A.SKY_LIGHT_COLOR, endInput).rgb())
        assertEquals(0.0f, eval(A.SKY_LIGHT_FACTOR, endInput))
        assertEquals(0, skyDarkening(eval(A.SKY_LIGHT_LEVEL, endInput)))
    }

    @Test
    fun `sky darkening`() {
        assertEquals(0, skyDarkening(eval(A.SKY_LIGHT_LEVEL, input(6000))))
        assertEquals(11, skyDarkening(eval(A.SKY_LIGHT_LEVEL, input(18000))))
        assertEquals(11.5625f, eval(A.SKY_LIGHT_LEVEL, input(6000, rain = 1.0f)))
        assertEquals(3, skyDarkening(11.5625f))
        assertEquals(1, skyDarkening(13.28125f))
        assertEquals(9.19921875f, eval(A.SKY_LIGHT_LEVEL, input(6000, rain = 1.0f, thunder = 1.0f)))
        assertEquals(5, skyDarkening(9.19921875f))
    }

    @Test
    fun `cloud color by day and night`() {
        assertEquals(0xccffffff.toInt(), eval(A.CLOUD_COLOR, input(6000)).argb())
        assertEquals(192.33f, eval(A.CLOUD_HEIGHT, input(6000)))
        assertEquals(0xcc191926.toInt(), eval(A.CLOUD_COLOR, input(18000)).argb())
    }

    @Test
    fun `sampler interpolates and drops unread attributes`() {
        var value = 0.0f
        val sampler = EnvironmentSampler { value }
        value = 10.0f
        assertEquals(10.0f, sampler[A.FOG_START, 0.5f])
        sampler.tick()
        value = 20.0f
        assertEquals(15.0f, sampler[A.FOG_START, 0.5f])
        assertEquals(20.0f, sampler[A.SUN_ANGLE, 0.5f])
        sampler.tick()
        sampler.tick()
        value = 30.0f
        assertEquals(30.0f, sampler[A.FOG_START, 0.25f])
        assertEquals(355.0f, AttributeKind.Angle.wrapped(0.5f, 350.0f, 0.0f), 0.001f)
        assertEquals(180.0f, AttributeKind.Angle.wrapped(0.5f, 0.0f, 180.0f))
    }

    @Test
    fun `a reset sampler has the default values until the next tick`() {
        var value = 10.0f
        val sampler = EnvironmentSampler { value }
        assertEquals(10.0f, sampler[A.FOG_START, 0.5f])
        sampler.reset()
        value = 20.0f
        assertEquals(A.FOG_START.default, sampler[A.FOG_START, 0.5f])
        assertEquals(A.FOG_START.default, sampler.current(A.FOG_START))
        assertNull(sampler.cached(A.FOG_START))
        sampler.tick()
        assertNull(sampler.cached(A.FOG_START))
        assertEquals(20.0f, sampler[A.FOG_START, 0.5f])
        sampler.tick()
        value = 30.0f
        assertEquals(25.0f, sampler[A.FOG_START, 0.5f])
    }

    @Test
    fun `color modifiers`() {
        assertEquals(0x0f0f15, EnvColor.lerpInt(0.5f, 0x0a0a0a, 0x141420) and 0xFFFFFF)
        assertEquals(0.75f, AttributeModifier.FloatAlphaBlend(1.0f, 0.5f).apply(0.5f))
    }

    @Test
    fun `double uniforms carry single precision`() {
        assertEquals(Math.scalb(1.0, -26), draw(1, 0), 0.0)
        assertEquals(1.0, draw((1 shl 26) - 1, (1 shl 27) - 1), 0.0)
        assertEquals(3.7252903e-9, draw(0, (1 shl 25) + 1), 1e-16)
        assertEquals(Math.scalb(1.0, -28), draw(0, (1 shl 25) + 1), 0.0)
    }

    private fun draw(high: Int, low: Int) = LegacyRandom.double((high.toLong() shl 27) + low)

    @Test
    fun `all environment attributes are registered and only syncable ones are kept`() {
        assertEquals(52, A.ATTRIBUTES.size)
        assertEquals(34, A.ATTRIBUTES.count { it.syncable })
        assertEquals(18, A.ATTRIBUTES.count { !it.syncable })
        assertTrue(A.FAST_LAVA.syncable)
        assertTrue(A.PIGLINS_ZOMBIFY.syncable)
        assertTrue(!A.BEES_STAY_IN_HIVE.syncable && !A.BED_RULE.syncable && !A.VILLAGER_ACTIVITY.syncable)

        val parsed = AttributeModifier.parseMap(mapOf("minecraft:gameplay/fast_lava" to true, "minecraft:gameplay/bees_stay_in_hive" to true))
        assertEquals(setOf(A.FAST_LAVA), parsed.keys)
        assertEquals(Override(true), parsed[A.FAST_LAVA])
        assertFailsWith<IllegalArgumentException> { AttributeModifier.parseMap(mapOf("minecraft:gameplay/bees_stay_in_hive" to "true")) }
        assertFailsWith<IllegalArgumentException> { AttributeModifier.parseMap(mapOf("minecraft:visual/unknown" to 1.0f)) }
        assertFailsWith<IllegalArgumentException> { AttributeModifier.parseMap(mapOf("minecraft:visual/star_brightness" to 2.0f)) }
        assertFailsWith<IllegalArgumentException> { AttributeModifier.parseMap(mapOf("minecraft:gameplay/fast_lava" to mapOf("modifier" to "add", "argument" to 1.0f))) }
        assertFailsWith<IllegalArgumentException> { AttributeModifier.parseMap(mapOf("minecraft:gameplay/fast_lava" to mapOf("modifier" to "mystery", "argument" to true))) }
        assertFailsWith<IllegalArgumentException> { AttributeModifier.parseMap(mapOf("minecraft:audio/ambient_sounds" to mapOf("mood" to mapOf("sound" to mapOf("sound_id" to 5))))) }
    }

    @Test
    fun `bed rules are a map with both conditions`() {
        fun parse(value: Any?) = AttributeModifier.parseStrict(A.BED_RULE, value)
        val rule = mapOf("can_sleep" to "always", "can_set_spawn" to "never")
        val expected = Override(BedRule(BedRule.Condition.ALWAYS, BedRule.Condition.NEVER, destroyOnUse = false, destroyOnLeave = false, errorMessage = null))
        assertEquals(expected, parse(rule))
        assertEquals(expected, parse(mapOf("modifier" to "override", "argument" to rule)))
        assertEquals(true, ((parse(rule + mapOf("destroy_on_use" to true, "error_message" to "no")) as Override).value as BedRule).destroyOnUse)
        for (unreadable in listOf(
            "always", emptyMap<String, Any>(), mapOf("can_sleep" to "always"), mapOf("can_set_spawn" to "never"), rule + ("can_sleep" to "sometimes"), rule + ("destroy_on_use" to "yes"), rule + ("error_message" to 5),
        )) assertEquals(Override(BedRule.BED), parse(unreadable), "$unreadable")
        for (invalid in listOf(5, mapOf("modifier" to "or", "argument" to rule), mapOf("modifier" to "append", "argument" to rule))) {
            assertFailsWith<IllegalArgumentException> { parse(invalid) }
        }
        assertEquals(false, A.BED_RULE.kind.interpolates)

        val message = mapOf("translate" to "block.minecraft.bed.no_sleep")
        assertEquals(BedRule(BedRule.Condition.WHEN_DARK, BedRule.Condition.ALWAYS, errorMessage = message), A.BED_RULE.default)
        assertEquals(BedRule(BedRule.Condition.WHEN_DARK, BedRule.Condition.NEVER, destroyOnLeave = true, errorMessage = message), A.STRAW_BED_RULE.default)
    }

    @Test
    fun `named easings and cubic bezier easing`() {
        val names = listOf(
            "constant", "linear", "in_quad", "out_quad", "in_out_quad",
            "in_cubic", "out_cubic", "in_out_cubic", "in_quart", "out_quart", "in_out_quart",
            "in_quint", "out_quint", "in_out_quint", "in_sine", "out_sine", "in_out_sine",
            "in_expo", "out_expo", "in_out_expo", "in_circ", "out_circ", "in_out_circ",
            "in_back", "out_back", "in_out_back", "out_bounce", "in_bounce", "in_out_bounce",
            "in_elastic", "out_elastic", "in_out_elastic",
        )
        assertEquals(32, names.toSet().size)
        for (name in names) {
            assertEquals(0.0f, Easings.parse(name).ease(0.0f), 0.0001f, name)
        }
        assertEquals(0.0f, Easings.parse("constant").ease(0.75f))
        assertEquals(0.5f, Easings.parse("linear").ease(0.5f))
        assertEquals(-0.09953f, Easings.parse("in_out_back").ease(0.25f), 0.001f)
        assertEquals(1.09953f, Easings.parse("in_out_back").ease(0.75f), 0.001f)
        val bezier = Easings.parse(mapOf("cubic_bezier" to listOf(0.25f, 0.1f, 0.25f, 1.0f)))
        assertEquals(0.8024f, bezier.ease(0.5f), 0.002f)
        assertFailsWith<IllegalArgumentException> { Easings.parse("unknown") }
        assertFailsWith<IllegalArgumentException> { Easings.parse(mapOf("cubic_bezier" to listOf(1.5f, 0.0f, 0.0f, 1.0f))) }
        assertFailsWith<IllegalArgumentException> { Easings.parse(mapOf("cubic_bezier" to listOf(0.0f, 0.0f, 0.0f))) }
        assertFailsWith<IllegalArgumentException> { Easings.parse(mapOf("other" to listOf(0.0f, 0.0f, 0.0f, 1.0f))) }
    }

    @Test
    fun `timelines sample their own clock`() {
        val clock = minecraft("the_end")
        val timeline = Timeline(minecraft("test"), 10, listOf(TimelineTrack(A.CLOUD_HEIGHT, listOf(Keyframe(0, 100.0f), Keyframe(10, 200.0f)))), clock)
        val dimension = DimensionEnvironment(timelines = listOf(timeline))
        fun value(input: EnvironmentInput) = Environment.evaluate(A.CLOUD_HEIGHT, input, position)
        val base = EnvironmentInput(dimension, null, true, { _, _, _ -> null }, emptySet(), 0L)
        assertEquals(100.0f, value(base))
        val byClock = EnvironmentInput(dimension, null, true, { _, _, _ -> null }, emptySet(), 0L, clocks = { if (it == clock) 9L else 0L })
        assertEquals(190.0f, value(byClock))
    }

    @Test
    fun `the moon phase and the sky occluder come from the biome at the camera, not from its neighbours`() {
        val west: AttributeMap = mapOf(A.HAS_SKY_OCCLUDER to Override(false), A.MOON_PHASE to Override(MoonPhases.NEW_MOON))
        val east: AttributeMap = mapOf(A.HAS_SKY_OCCLUDER to Override(true), A.MOON_PHASE to Override(MoonPhases.FIRST_QUARTER))
        val input = EnvironmentInput(DimensionEnvironment(), null, true, { x, _, _ -> if (x < 8) west else east }, setOf(A.HAS_SKY_OCCLUDER, A.MOON_PHASE), 0L)
        fun <T : Any> at(attribute: EnvironmentAttribute<T>, x: Double) = Environment.evaluate(attribute, input, Vec3d(x, 64.0, 8.0))
        assertEquals(false, at(A.HAS_SKY_OCCLUDER, 7.9))
        assertEquals(true, at(A.HAS_SKY_OCCLUDER, 8.1))
        assertEquals(MoonPhases.NEW_MOON, at(A.MOON_PHASE, 7.9))
        assertEquals(MoonPhases.FIRST_QUARTER, at(A.MOON_PHASE, 8.1))
    }

    @Test
    fun `timeline tracks interpolate the parts of a blend`() {
        fun value(attribute: EnvironmentAttribute<*>, modifier: String, from: Map<String, Float>, to: Map<String, Float>, time: Long): Any {
            val keyframes = listOf(mapOf("ticks" to 0, "value" to from), mapOf("ticks" to 10, "value" to to))
            val data = mapOf("clock" to "minecraft:overworld", "period_ticks" to 20, "tracks" to mapOf(attribute.identifier.toString() to mapOf("modifier" to modifier, "keyframes" to keyframes)))
            val dimension = DimensionEnvironment(attributes = mapOf(A.SKY_COLOR to Override(EnvColor.WHITE)), timelines = listOf(Timelines.decode(minecraft("test"), data)))
            return Environment.evaluate(attribute, EnvironmentInput(dimension, null, true, { _, _, _ -> null }, emptySet(), time), position)
        }
        val height = { time: Long -> value(A.CLOUD_HEIGHT, "alpha_blend", mapOf("value" to 100.0f, "alpha" to 0.0f), mapOf("value" to 300.0f, "alpha" to 1.0f), time) as Float }
        assertEquals(192.33f, height(0L), 0.001f)
        assertEquals(196.165f, height(5L), 0.001f) // halfway to 200
        assertEquals(300.0f, height(10L), 0.001f)
        val sky = { time: Long -> value(A.SKY_COLOR, "blend_to_gray", mapOf("brightness" to 0.0f, "factor" to 0.0f), mapOf("brightness" to 1.0f, "factor" to 1.0f), time) as EnvColor }
        assertEquals(1.0f, sky(0L).r, 0.001f)
        assertEquals(0.75f, sky(5L).r, 0.001f) // halfway to 0.5
        assertEquals(1.0f, sky(10L).r, 0.001f)
    }

    private fun track(attribute: EnvironmentAttribute<*>, modifier: String, from: Any, to: Any): TimelineTrack<*> {
        val keyframes = listOf(mapOf("ticks" to 0, "value" to from), mapOf("ticks" to 8, "value" to to))
        val data = mapOf("clock" to "minecraft:overworld", "tracks" to mapOf(attribute.identifier.toString() to mapOf("modifier" to modifier, "keyframes" to keyframes)))
        return Timelines.decode(minecraft("test"), data).tracks.single()
    }

    private fun TimelineTrack<*>.modifier(time: Long) = Timeline(minecraft("test"), null, listOf(this)).modifier(attribute, time)!!

    @Test
    fun `both numbers of a blend interpolate before it is applied once`() {
        val blend = track(A.FOG_START, "alpha_blend", mapOf("value" to 0.0f, "alpha" to 0.0f), mapOf("value" to 10.0f, "alpha" to 1.0f)).modifier(4L)
        assertEquals(AttributeModifier.FloatAlphaBlend(5.0f, 0.5f), blend)
        assertEquals(4.5f, blend.apply(4.0f))
        val gray = track(A.SKY_COLOR, "blend_to_gray", mapOf("brightness" to 0.2f, "factor" to 0.0f), mapOf("brightness" to 0.6f, "factor" to 1.0f)).modifier(2L) as AttributeModifier.BlendToGray
        assertEquals(0.3f, gray.brightness, 1.0E-6f)
        assertEquals(0.25f, gray.factor)
    }

    @Test
    fun `a bare number blends with alpha 1`() {
        assertEquals(AttributeModifier.FloatAlphaBlend(5.0f, 0.5f), track(A.FOG_START, "alpha_blend", mapOf("value" to 0.0f, "alpha" to 0.0f), 10.0f).modifier(4L))
        assertEquals(AttributeModifier.FloatAlphaBlend(7.0f, 1.0f), AttributeModifier.parse(A.FOG_START, mapOf("modifier" to "alpha_blend", "argument" to 7)))
    }

    @Test
    fun `the color of a blend interpolates every channel and its alpha`() {
        val blend = track(A.SKY_COLOR, "alpha_blend", "#00ff0000", "#ff0000ff").modifier(4L) as AttributeModifier.AlphaBlend
        assertEquals(EnvColor(0.5f, 0.0f, 0.5f, 0.5f), blend.source)
        assertEquals(EnvColor(0.25f, 0.5f, 0.75f), blend.apply(EnvColor(0.0f, 1.0f, 1.0f)))
    }

    @Test
    fun `a color darkened by a rain level that is not a number is drawn black`() {
        val rain = WorldWeather.SUNNY.withRain(Float.NaN).rain(1.0f)
        assertTrue(rain.isNaN())
        val color = EnvColor.WHITE.scale(1.0f - 0.5f * rain, 1.0f - 0.5f * rain, 1.0f)
        assertEquals(0x0000FF, color.rgb())
        assertEquals(0xFF0000FF.toInt(), color.argb())
    }

    @Test
    fun `sampling the biomes allocates for each biome, not for each of the 216 cells`() {
        val maps = Array<AttributeMap>(3) { mapOf(A.STAR_BRIGHTNESS to Override(it.toFloat())) }
        val threads = ManagementFactory.getThreadMXBean() as ThreadMXBean
        fun allocated(): Long {
            val before = threads.currentThreadAllocatedBytes
            repeat(1000) { Environment.sampleSources(Vec3d(1.0, 2.0, 3.0)) { x, _, _ -> maps[Math.floorMod(x shr 2, 3)] } }
            return (threads.currentThreadAllocatedBytes - before) / 1000
        }
        allocated()
        val bytes = allocated()
        assertTrue(bytes <= 2048, "$bytes bytes per sample")
    }

    @Test
    fun `more biomes than fit at first keep their order and weight`() {
        val maps = List<AttributeMap>(12) { mapOf(A.STAR_BRIGHTNESS to Override(it.toFloat())) }
        val seen = ArrayList<AttributeMap>()
        val sources = Environment.sampleSources(Vec3d(1.0, 2.0, 3.0)) { x, y, z -> maps[Math.floorMod((x shr 2) + (y shr 2) * 5 + (z shr 2) * 7, 12)].also { map -> if (seen.none { it === map }) seen += map } }
        assertEquals(12, sources.size)
        for ((index, source) in sources.withIndex()) assertTrue(source.first === seen[index])
        assertEquals(4096.0, sources.sumOf { it.second }, 1.0E-6)
    }
}
