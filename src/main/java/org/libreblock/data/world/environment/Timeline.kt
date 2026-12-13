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

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.time.MoonPhases
import kotlin.math.abs

/** Keyframe easing (rendering/sky, rule 18). */
fun interface Easing {
    fun ease(fraction: Float): Float

    companion object {
        val LINEAR = Easing { it }
        val CONSTANT = Easing { 0.0f }
    }
}

class CubicBezier(private val x1: Float, private val y1: Float, private val x2: Float, private val y2: Float) : Easing {
    private fun sample(t: Float, a: Float, b: Float): Float {
        val u = 1.0f - t
        return 3.0f * u * u * t * a + 3.0f * u * t * t * b + t * t * t
    }

    private fun slope(t: Float, a: Float, b: Float): Float {
        val u = 1.0f - t
        return 3.0f * u * u * a + 6.0f * u * t * (b - a) + 3.0f * t * t * (1.0f - b)
    }

    fun solve(x: Float): Float {
        var t = x
        for (i in 0 until 4) {
            val error = sample(t, x1, x2) - x
            if (abs(error) < TOLERANCE) return t
            val slope = slope(t, x1, x2)
            if (slope == 0.0f) break
            t -= (error / slope).coerceIn(-STEP_LIMIT, STEP_LIMIT)
        }
        if (t in 0.0f..1.0f && abs(sample(t, x1, x2) - x) < TOLERANCE) return t
        var low = 0.0f
        var high = 1.0f
        t = x
        for (i in 0 until 64) {
            val value = sample(t, x1, x2)
            if (abs(value - x) < TOLERANCE) break
            if (value < x) low = t else high = t
            t = (low + high) * 0.5f
        }
        return t
    }

    override fun ease(fraction: Float) = sample(solve(fraction), y1, y2)

    private companion object {
        const val TOLERANCE = 0.00001f
        const val STEP_LIMIT = 0.25f
    }
}

class Keyframe<T : Any>(val tick: Int, val value: T)

/** A track: keyframes at increasing whole ticks and the modifier built from the sampled value. */
class TimelineTrack<T : Any>(
    val attribute: EnvironmentAttribute<T>,
    val keyframes: List<Keyframe<T>>,
    val easing: Easing = Easing.LINEAR,
    val modifier: (T) -> AttributeModifier = { AttributeModifier.Override(it) },
) {

    fun sample(time: Long, period: Int?): T {
        if (keyframes.size == 1) return keyframes[0].value
        val sample = if (period != null) Math.floorMod(time, period.toLong()) else time
        val first = keyframes.first()
        val last = keyframes.last()
        val segments = ArrayList<Triple<Long, Long, Pair<T, T>>>(keyframes.size + 1)
        if (period != null) segments += Triple(last.tick.toLong() - period, first.tick.toLong(), last.value to first.value)
        for (index in 0 until keyframes.size - 1) {
            segments += Triple(keyframes[index].tick.toLong(), keyframes[index + 1].tick.toLong(), keyframes[index].value to keyframes[index + 1].value)
        }
        if (period != null) segments += Triple(last.tick.toLong(), first.tick.toLong() + period, last.value to first.value)
        val segment = segments.firstOrNull { it.second > sample } ?: segments.last()
        val (start, end, values) = segment
        if (sample <= start) return values.first
        if (sample >= end) return values.second
        val fraction = easing.ease((sample - start).toFloat() / (end - start).toFloat())
        return attribute.kind.lerp(fraction, values.first, values.second)
    }
}

class Timeline(val identifier: ResourceLocation, val period: Int?, val tracks: List<TimelineTrack<*>>) {

    fun modifier(attribute: EnvironmentAttribute<*>, time: Long): AttributeModifier? {
        for (index in tracks.indices) {
            val track = tracks[index]
            if (track.attribute == attribute) return track.modifierAt(time, period)
        }
        return null
    }

    private fun <T : Any> TimelineTrack<T>.modifierAt(time: Long, period: Int?) = modifier(sample(time, period))
}

/** The shipped day and moon timelines (rendering/sky, rules 17 to 20, Data and identifiers). */
object Timelines {
    val ANGLE_EASING = CubicBezier(0.362f, 0.241f, 0.638f, 0.759f)

    private fun rgb(vararg frames: Pair<Int, Int>) = frames.map { Keyframe(it.first, EnvColor.rgb(it.second)) }
    private fun argb(vararg frames: Pair<Int, Number>) = frames.map { Keyframe(it.first, EnvColor.argb(it.second.toLong().toInt())) }
    private fun floats(vararg frames: Pair<Int, Float>) = frames.map { Keyframe(it.first, it.second) }
    private fun multiply(value: Any) = AttributeModifier.Multiply(value)

    val DAY = Timeline(
        minecraft("day"), 24000, listOf(
            TimelineTrack(EnvironmentAttributes.SUN_ANGLE, floats(6000 to 360.0f, 6000 to 0.0f), ANGLE_EASING),
            TimelineTrack(EnvironmentAttributes.MOON_ANGLE, floats(6000 to 540.0f, 6000 to 180.0f), ANGLE_EASING),
            TimelineTrack(EnvironmentAttributes.STAR_ANGLE, floats(6000 to 360.0f, 6000 to 0.0f), ANGLE_EASING),
            TimelineTrack(EnvironmentAttributes.SKY_COLOR, rgb(133 to 0xffffff, 11867 to 0xffffff, 13670 to 0x000000, 22330 to 0x000000), modifier = ::multiply),
            TimelineTrack(EnvironmentAttributes.FOG_COLOR, rgb(133 to 0xffffff, 11867 to 0xffffff, 13670 to 0x0f0f16, 22330 to 0x0f0f16), modifier = ::multiply),
            TimelineTrack(EnvironmentAttributes.CLOUD_COLOR, argb(133 to 0xffffffff, 11867 to 0xffffffff, 13670 to 0xff191926, 22330 to 0xff191926), modifier = ::multiply),
            TimelineTrack(EnvironmentAttributes.SKY_LIGHT_COLOR, rgb(730 to 0xffffff, 11270 to 0xffffff, 13140 to 0x7a7aff, 22860 to 0x7a7aff), modifier = ::multiply),
            TimelineTrack(EnvironmentAttributes.SKY_LIGHT_FACTOR, floats(730 to 1.0f, 11270 to 1.0f, 13140 to 0.24f, 22860 to 0.24f), modifier = ::multiply),
            TimelineTrack(EnvironmentAttributes.SKY_LIGHT_LEVEL, floats(133 to 1.0f, 11867 to 1.0f, 13670 to 0.26666668f, 22330 to 0.26666668f), modifier = ::multiply),
            TimelineTrack(
                EnvironmentAttributes.STAR_BRIGHTNESS, floats(
                    92 to 0.037f, 627 to 0.0f, 11373 to 0.0f, 11732 to 0.016f, 11959 to 0.044f, 12399 to 0.143f, 12729 to 0.258f,
                    13228 to 0.5f, 22772 to 0.5f, 23032 to 0.364f, 23356 to 0.225f, 23758 to 0.101f,
                ), modifier = { AttributeModifier.Maximum(it) }
            ),
            TimelineTrack(
                EnvironmentAttributes.SUNRISE_SUNSET_COLOR, argb(
                    71 to 0x5fefa333, 310 to 0x29f5ba33, 565 to 0x06fbd433, 730 to 0x00ffe533, 11270 to 0x00ffe533, 11397 to 0x04fcd833,
                    11522 to 0x0ff9cb33, 11690 to 0x29f5ba33, 11929 to 0x5fefa333, 12243 to 0xb1e78733, 12358 to 0xcce47e33, 12512 to 0xe9e07233,
                    12613 to 0xf6dd6b33, 12732 to 0xfeda6333, 12841 to 0xfed75c33, 13035 to 0xecd25133, 13252 to 0xc1cc4733, 13775 to 0x36be3733,
                    13888 to 0x1fbb3533, 14039 to 0x09b73333, 14192 to 0x00b33333, 21807 to 0x00b23333, 21961 to 0x09b73333, 22112 to 0x1fbb3533,
                    22225 to 0x36be3733, 22748 to 0xc1cc4733, 22965 to 0xecd25133, 23159 to 0xfed75c33, 23272 to 0xfeda6333, 23488 to 0xe9e07233,
                    23642 to 0xcce47e33, 23757 to 0xb1e78733,
                )
            ),
            TimelineTrack(EnvironmentAttributes.FIREFLY_BUSH_SOUNDS, listOf(Keyframe(12600, true), Keyframe(23401, false)), modifier = { AttributeModifier.Or(it) }),
            TimelineTrack(EnvironmentAttributes.CREAKING_ACTIVE, listOf(Keyframe(12600, true), Keyframe(23401, false)), modifier = { AttributeModifier.Or(it) }),
        )
    )

    val MOON = Timeline(
        minecraft("moon"), 192000, listOf(
            TimelineTrack(EnvironmentAttributes.MOON_PHASE, MoonPhases.entries.mapIndexed { index, phase -> Keyframe(index * 24000, phase) }),
        )
    )

    /** Timelines of the `minecraft:in_overworld` tag; the nether and end tags hold no day or moon track. */
    val IN_OVERWORLD = listOf(DAY, MOON)

    operator fun get(identifier: ResourceLocation) = when (identifier) {
        DAY.identifier -> listOf(DAY)
        MOON.identifier -> listOf(MOON)
        minecraft("in_overworld") -> IN_OVERWORLD
        else -> emptyList()
    }
}
