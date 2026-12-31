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
import org.libreblock.data.registries.identified.ResourceLocationUtil
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.time.MoonPhases
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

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

/** Named easing functions and cubic bezier easing of timeline tracks (data/synced-registries; rendering/sky). */
object Easings {
    private val NAMES: Map<String, Easing> = linkedMapOf<String, Easing>().apply {
        fun add(name: String, easing: (Float) -> Float) { put(name, Easing(easing)) }
        add("constant") { 0.0f }
        add("linear") { it }
        add("in_quad") { it * it }
        add("out_quad") { 1.0f - (1.0f - it).let { t -> t * t } }
        add("in_out_quad") { if (it < 0.5f) 2.0f * it * it else 1.0f - 2.0f * (1.0f - it) * (1.0f - it) }
        add("in_cubic") { it * it * it }
        add("out_cubic") { 1.0f - (1.0f - it).let { t -> t * t * t } }
        add("in_out_cubic") { if (it < 0.5f) 4.0f * it * it * it else 1.0f - (-2.0f * it + 2.0f).pow(3) / 2.0f }
        add("in_quart") { it * it * it * it }
        add("out_quart") { 1.0f - (1.0f - it).let { t -> t * t * t * t } }
        add("in_out_quart") { if (it < 0.5f) 8.0f * it * it * it * it else 1.0f - (-2.0f * it + 2.0f).pow(4) / 2.0f }
        add("in_quint") { it * it * it * it * it }
        add("out_quint") { 1.0f - (1.0f - it).let { t -> t * t * t * t * t } }
        add("in_out_quint") { if (it < 0.5f) 16.0f * it * it * it * it * it else 1.0f - (-2.0f * it + 2.0f).pow(5) / 2.0f }
        add("in_sine") { 1.0f - cos(it * (Math.PI / 2.0)).toFloat() }
        add("out_sine") { sin(it * (Math.PI / 2.0)).toFloat() }
        add("in_out_sine") { -(cos(Math.PI * it.toDouble()).toFloat() - 1.0f) / 2.0f }
        add("in_expo") { if (it == 0.0f) 0.0f else 2.0.pow((10.0 * it - 10.0).toDouble()).toFloat() }
        add("out_expo") { if (it == 1.0f) 1.0f else 1.0f - 2.0.pow((-10.0 * it).toDouble()).toFloat() }
        add("in_out_expo") {
            when {
                it == 0.0f -> 0.0f
                it == 1.0f -> 1.0f
                it < 0.5f -> 2.0.pow((20.0 * it - 10.0).toDouble()).toFloat() / 2.0f
                else -> (2.0f - 2.0.pow((-20.0 * it + 10.0).toDouble()).toFloat()) / 2.0f
            }
        }
        add("in_circ") { 1.0f - sqrt((1.0 - it * it).coerceAtLeast(0.0)).toFloat() }
        add("out_circ") { sqrt((1.0 - (it - 1.0f) * (it - 1.0f)).coerceAtLeast(0.0)).toFloat() }
        add("in_out_circ") {
            if (it < 0.5f) (1.0f - sqrt((1.0 - 4.0 * it * it).coerceAtLeast(0.0)).toFloat()) / 2.0f
            else (sqrt((1.0 - (-2.0 * it + 2.0).let { t -> t * t }).coerceAtLeast(0.0)).toFloat() + 1.0f) / 2.0f
        }
        val c1 = 1.70158f
        val c3 = c1 + 1.0f
        add("in_back") { c3 * it * it * it - c1 * it * it }
        add("out_back") { 1.0f + c3 * (it - 1.0f).let { t -> t * t * t } + c1 * (it - 1.0f) * (it - 1.0f) }
        add("in_out_back") {
            val c2 = c1 * 1.525f
            if (it < 0.5f) {
                val t = 2.0f * it
                t * t * ((c2 + 1.0f) * t - c2) / 2.0f
            } else {
                val t = 2.0f * it - 2.0f
                (t * t * ((c2 + 1.0f) * t + c2) + 2.0f) / 2.0f
            }
        }
        fun outBounce(t: Float): Float {
            var x = t
            return when {
                x < 1.0f / 2.75f -> 7.5625f * x * x
                x < 2.0f / 2.75f -> { x -= 1.5f / 2.75f; 7.5625f * x * x + 0.75f }
                x < 2.5f / 2.75f -> { x -= 2.25f / 2.75f; 7.5625f * x * x + 0.9375f }
                else -> { x -= 2.625f / 2.75f; 7.5625f * x * x + 0.984375f }
            }
        }
        add("out_bounce") { outBounce(it) }
        add("in_bounce") { 1.0f - outBounce(1.0f - it) }
        add("in_out_bounce") { if (it < 0.5f) (1.0f - outBounce(1.0f - 2.0f * it)) / 2.0f else (1.0f + outBounce(2.0f * it - 1.0f)) / 2.0f }
        fun inElastic(t: Float): Float = when {
            t == 0.0f -> 0.0f
            t == 1.0f -> 1.0f
            else -> -(2.0.pow((10.0 * t - 10.0).toDouble()).toFloat()) * sin((10.0 * t - 10.75) * (2.0 * Math.PI / 3.0)).toFloat()
        }
        fun outElastic(t: Float): Float = when {
            t == 0.0f -> 0.0f
            t == 1.0f -> 1.0f
            else -> 2.0.pow((-10.0 * t).toDouble()).toFloat() * sin((10.0 * t - 0.75) * (2.0 * Math.PI / 3.0)).toFloat() + 1.0f
        }
        add("in_elastic") { inElastic(it) }
        add("out_elastic") { outElastic(it) }
        add("in_out_elastic") {
            when {
                it == 0.0f -> 0.0f
                it == 1.0f -> 1.0f
                it < 0.5f -> -(2.0.pow((20.0 * it - 10.0).toDouble()).toFloat()) * sin((20.0 * it - 11.125) * (2.0 * Math.PI / 4.5)).toFloat() / 2.0f
                else -> 2.0.pow((-20.0 * it + 10.0).toDouble()).toFloat() * sin((20.0 * it - 11.125) * (2.0 * Math.PI / 4.5)).toFloat() / 2.0f + 1.0f
            }
        }
    }

    fun parse(value: Any?): Easing = when (value) {
        null -> Easing.LINEAR
        is String -> {
            val name = value.removePrefix("minecraft:")
            NAMES[name] ?: throw IllegalArgumentException("Unknown easing $value")
        }

        is Map<*, *> -> {
            require(value.size == 1 && "cubic_bezier" in value) { "Unknown easing $value" }
            val values = value["cubic_bezier"] as? List<*> ?: throw IllegalArgumentException("Invalid cubic bezier $value")
            require(values.size == 4 && values.all { it is Number }) { "Invalid cubic bezier $value" }
            val floats = values.map { (it as Number).toFloat() }
            require(floats[0] in 0.0f..1.0f && floats[2] in 0.0f..1.0f) { "Cubic bezier control points out of range $value" }
            CubicBezier(floats[0], floats[1], floats[2], floats[3])
        }

        else -> throw IllegalArgumentException("Invalid easing $value")
    }
}

class Keyframe<T : Any>(val tick: Int, val value: T)

/** A track: keyframes at increasing whole ticks and the modifier built from the sampled value. */
class TimelineTrack<T : Any>(
    val attribute: EnvironmentAttribute<T>,
    val keyframes: List<Keyframe<T>>,
    val easing: Easing = Easing.LINEAR,
    val lerp: (Float, T, T) -> T = attribute.kind::lerp,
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
        return lerp(fraction, values.first, values.second)
    }
}

class Timeline(val identifier: ResourceLocation, val period: Int?, val tracks: List<TimelineTrack<*>>, val clock: ResourceLocation = minecraft("overworld")) {

    operator fun contains(attribute: EnvironmentAttribute<*>) = tracks.any { it.attribute == attribute }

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

    /** Decodes one synchronized `minecraft:timeline` entry, validating every track and dropping non-syncable ones. */
    fun decode(identifier: ResourceLocation, data: Map<*, *>): Timeline {
        val clock = ResourceLocationUtil.identifier(data["clock"] as? String ?: throw IllegalArgumentException("Timeline $identifier has no clock"))
        val period = (data["period_ticks"] as? Number)?.toInt()
        if (period != null) require(period >= 1) { "Timeline period must be positive" }
        val rawTracks = if ("tracks" in data) data["tracks"] as? Map<*, *> ?: throw IllegalArgumentException("Invalid tracks $identifier") else emptyMap<Any, Any>()
        val tracks = rawTracks.mapNotNull { (key, value) ->
            val attribute = EnvironmentAttributes[ResourceLocationUtil.identifier(key.toString())] ?: throw IllegalArgumentException("Unknown track attribute $key")
            val track = decodeTrack(attribute, value as? Map<*, *> ?: throw IllegalArgumentException("Invalid track $key"), period)
            if (attribute.syncable) track else null
        }
        return Timeline(identifier, period, tracks, clock)
    }

    private fun parseFloat(value: Any?, field: String): Float = (value as? Number)?.toFloat() ?: throw IllegalArgumentException("Expected number $field")

    private fun parseTrackValue(attribute: EnvironmentAttribute<*>, modifier: String, value: Any?): Any {
        fun parsed() = attribute.kind.parse(value)?.also { require(attribute.kind.valid(it)) { "Value $value out of range for ${attribute.identifier}" } } ?: throw IllegalArgumentException("Invalid value $value for ${attribute.identifier}")
        fun number() = parseFloat(value, "track value").also { if (attribute.kind is AttributeKind.FloatKind) require(attribute.kind.valid(it)) { "Value $value out of range for ${attribute.identifier}" } }
        val kind = attribute.kind
        return when (modifier) {
            "override" -> parsed()
            "multiply", "add", "subtract" -> when (kind) {
                is AttributeKind.ColorKind -> kind.parse(value) ?: throw IllegalArgumentException("Invalid color $value")
                is AttributeKind.FloatKind, AttributeKind.Angle -> number()
                else -> throw IllegalArgumentException("Modifier $modifier is not valid for ${attribute.identifier}")
            }

            "maximum", "minimum" -> {
                require(kind is AttributeKind.FloatKind || kind === AttributeKind.Angle) { "Modifier $modifier is not valid for ${attribute.identifier}" }
                number()
            }

            "or", "and", "nand", "nor", "xor", "xnor" -> {
                require(kind === AttributeKind.Bool) { "Modifier $modifier is not valid for ${attribute.identifier}" }
                (value as? Boolean ?: (value as? Number)?.let { it.toInt() != 0 } ?: throw IllegalArgumentException("Invalid boolean $value"))
            }

            "append" -> kind.parse(value) as? List<*> ?: throw IllegalArgumentException("Modifier append is not valid for ${attribute.identifier}")
            "alpha_blend" -> when (kind) {
                is AttributeKind.ColorKind -> AttributeKind.ColorKind(true).parse(value) ?: throw IllegalArgumentException("Invalid color $value")
                is AttributeKind.FloatKind, AttributeKind.Angle -> {
                    if (value is Number) return value.toFloat() to 1.0f
                    val map = value as? Map<*, *> ?: throw IllegalArgumentException("Invalid alpha_blend $value")
                    val argument = map["value"]?.let { parseFloat(it, "value") } ?: 0.0f
                    val alpha = map["alpha"]?.let { parseFloat(it, "alpha") } ?: 1.0f
                    argument to alpha
                }

                else -> throw IllegalArgumentException("Modifier alpha_blend is not valid for ${attribute.identifier}")
            }

            "blend_to_gray" -> {
                require(kind is AttributeKind.ColorKind) { "Modifier blend_to_gray is not valid for ${attribute.identifier}" }
                val map = value as? Map<*, *> ?: throw IllegalArgumentException("Invalid blend_to_gray $value")
                (map["brightness"]?.let { parseFloat(it, "brightness") } ?: 1.0f) to (map["factor"]?.let { parseFloat(it, "factor") } ?: 0.0f)
            }

            else -> throw IllegalArgumentException("Unknown track modifier $modifier for ${attribute.identifier}")
        }
    }

    private fun keyframes(ticks: List<Int>, period: Int?) {
        require(ticks.isNotEmpty()) { "Empty keyframes" }
        for ((index, tick) in ticks.withIndex()) {
            require(tick >= 0) { "Negative keyframe tick" }
            if (period != null) require(tick <= period) { "Keyframe $tick outside period $period" }
            if (index > 0) require(tick >= ticks[index - 1]) { "Keyframes out of order" }
        }
        if (ticks.size <= 1) return
        var prior = ticks.last()
        var repeats = 0
        for (tick in ticks) {
            if (tick == prior) {
                require(++repeats <= 2) { "Too many keyframes on tick $tick" }
            } else {
                repeats = 0
            }
            prior = tick
        }
    }

    /** The two numbers of a float `alpha_blend` or a `blend_to_gray` argument interpolate each on its own. */
    private fun lerpBlend(t: Float, from: Any, to: Any): Any {
        fun part(from: Any?, to: Any?) = (from as Float) + t * ((to as Float) - from)
        from as Pair<*, *>
        to as Pair<*, *>
        return part(from.first, to.first) to part(from.second, to.second)
    }

    @Suppress("UNCHECKED_CAST")
    private fun decodeTrack(attribute: EnvironmentAttribute<*>, data: Map<*, *>, period: Int?): TimelineTrack<*> {
        val modifierName = (data["modifier"] as? String ?: "override").removePrefix("minecraft:")
        val easing = Easings.parse(data["ease"])
        val keyframes = data["keyframes"] as? List<*> ?: throw IllegalArgumentException("Missing keyframes")
        require(keyframes.isNotEmpty()) { "Empty keyframes" }
        val frames = ArrayList<Keyframe<Any>>(keyframes.size)
        for (entry in keyframes) {
            val map = entry as? Map<*, *> ?: throw IllegalArgumentException("Invalid keyframe $entry")
            val ticks = (map["ticks"] as? Number)?.toInt() ?: throw IllegalArgumentException("Missing keyframe ticks")
            require(ticks >= 0) { "Negative keyframe tick" }
            frames += Keyframe(ticks, parseTrackValue(attribute, modifierName, map["value"]))
        }
        keyframes(frames.map { it.tick }, period)
        val attr = attribute as EnvironmentAttribute<Any>
        val modifier: (Any) -> AttributeModifier = when (modifierName) {
            "override" -> { value -> AttributeModifier.Override(value) }
            "multiply" -> { value -> AttributeModifier.Multiply(value) }
            "add" -> { value -> AttributeModifier.Add(value) }
            "subtract" -> { value -> AttributeModifier.Subtract(value) }
            "maximum" -> { value -> AttributeModifier.Maximum(value as Float) }
            "minimum" -> { value -> AttributeModifier.Minimum(value as Float) }
            "or" -> { value -> AttributeModifier.Or(value as Boolean) }
            "and" -> { value -> AttributeModifier.And(value as Boolean) }
            "nand" -> { value -> AttributeModifier.Nand(value as Boolean) }
            "nor" -> { value -> AttributeModifier.Nor(value as Boolean) }
            "xor" -> { value -> AttributeModifier.Xor(value as Boolean) }
            "xnor" -> { value -> AttributeModifier.Xnor(value as Boolean) }
            "append" -> { value -> AttributeModifier.Append(value as List<*>) }
            "alpha_blend" -> {
                if (attribute.kind is AttributeKind.ColorKind) { value -> AttributeModifier.AlphaBlend(value as EnvColor) }
                else { value -> val pair = value as Pair<*, *>; AttributeModifier.FloatAlphaBlend(pair.first as Float, pair.second as Float) }
            }

            "blend_to_gray" -> { value -> val pair = value as Pair<*, *>; AttributeModifier.BlendToGray(pair.first as Float, pair.second as Float) }
            else -> throw IllegalArgumentException("Unknown track modifier $modifierName")
        }
        val lerp: (Float, Any, Any) -> Any = if (frames.first().value is Pair<*, *>) ::lerpBlend else attr.kind::lerp
        return TimelineTrack(attr, frames, easing, lerp, modifier)
    }
}
