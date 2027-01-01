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
import org.libreblock.data.registries.identified.ResourceLocation
import kotlin.math.floor

typealias AttributeMap = Map<EnvironmentAttribute<*>, AttributeModifier>

/** The attributes of the biome at a block; no plain function type, that would box the coordinates of every lookup. */
fun interface BiomeAttributes {
    operator fun invoke(x: Int, y: Int, z: Int): AttributeMap?
}

/** The inputs of one attribute evaluation: dimension, biomes, clocks, weather and flash (rendering/sky, rules 1 to 6). */
class EnvironmentInput(
    val dimension: DimensionEnvironment,
    val dimensionKey: ResourceLocation?,
    val hasSkyLight: Boolean = true,
    val biomes: BiomeAttributes? = null,
    val supplied: Set<EnvironmentAttribute<*>> = emptySet(),
    val clock: Long = 0L,
    val rain: Float = 0.0f,
    val thunder: Float = 0.0f,
    val flash: Boolean = false,
    val clocks: ((ResourceLocation) -> Long)? = null,
    /** The switched off layers of an attribute, as indices of [Environment.layers] */
    val disabled: Map<EnvironmentAttribute<*>, Set<Int>> = emptyMap(),
) {
    val weather get() = hasSkyLight && !dimension.hasCeiling && dimensionKey != DimensionEnvironment.END
}

/** The kinds of the layers an attribute is made of. */
enum class EnvironmentLayerKinds(val key: String) {
    TIMELINE("debug.environment.layer.timeline"),
    BIOME("debug.environment.layer.biome"),
    CONSTANT("debug.environment.layer.constant"),
    TIME_BASED("debug.environment.layer.time_based"),
    POSITIONAL("debug.environment.layer.positional"),
}

/** One layer of an attribute evaluation, with its modifier, contributing sources or description and resulting value. */
data class EnvironmentLayer(
    val name: String,
    val modifier: AttributeModifier? = null,
    val value: Any,
    val sources: List<Pair<AttributeModifier, Double>>? = null,
    val detail: String? = null,
)

/** The evaluated value of an attribute together with the layers that produced it. */
class EnvironmentTrace<T : Any>(val attribute: EnvironmentAttribute<T>, val layers: List<EnvironmentLayer>, val result: T)

object Environment {
    private fun hasBiomeLayer(attribute: EnvironmentAttribute<*>, input: EnvironmentInput) = attribute.positional && input.biomes != null && attribute in input.supplied

    /** The layers of [attribute] in evaluation order, those that change nothing at the moment included. */
    fun layers(attribute: EnvironmentAttribute<*>, input: EnvironmentInput): List<EnvironmentLayerKinds> {
        val layers = ArrayList<EnvironmentLayerKinds>()
        if (attribute in input.dimension.attributes) layers += EnvironmentLayerKinds.CONSTANT
        if (hasBiomeLayer(attribute, input)) layers += EnvironmentLayerKinds.BIOME
        for (timeline in input.dimension.timelines) if (attribute in timeline) layers += EnvironmentLayerKinds.TIMELINE
        if (input.weather) for (map in WeatherLayers.PASSES) if (attribute in map) layers += EnvironmentLayerKinds.TIME_BASED
        if (WeatherLayers.flashes(attribute)) layers += EnvironmentLayerKinds.TIME_BASED
        return layers
    }

    /** Counts the layers of one evaluation and tells which of them are on. */
    private class Switches(val disabled: Set<Int>) {
        private var index = 0
        fun next() = index++ !in disabled
    }

    /** One-dimensional Gaussian tap weights for offsets -2 to +3 at fraction [f]. */
    fun weights(f: Float) = FloatArray(6) { PAIRS[it * 2] + f * (PAIRS[it * 2 + 1] - PAIRS[it * 2]) }

    private val PAIRS = floatArrayOf(1.0f, 0.0f, 4.0f, 1.0f, 6.0f, 4.0f, 4.0f, 6.0f, 1.0f, 4.0f, 0.0f, 1.0f)

    /** Weighted biome attribute maps grouped by map identity in first-encounter order (world/biome-blending 6.3). */
    fun sampleSources(position: Vec3d, biomes: BiomeAttributes): List<Pair<AttributeMap, Double>> {
        val sx = position.x * 0.25 - 0.5
        val sy = position.y * 0.25 - 0.5
        val sz = position.z * 0.25 - 0.5
        val ix = floor(sx).toInt()
        val iy = floor(sy).toInt()
        val iz = floor(sz).toInt()
        val wx = weightsDouble(sx - ix)
        val wy = weightsDouble(sy - iy)
        val wz = weightsDouble(sz - iz)
        val maps = ArrayList<AttributeMap>()
        var weights = DoubleArray(8)
        for (z in 0 until 6) for (x in 0 until 6) for (y in 0 until 6) {
            val qx = ix + x - 2
            val qy = iy + y - 2
            val qz = iz + z - 2
            val map = biomes(4 * qx + 2, 4 * qy + 2, 4 * qz + 2) ?: emptyMap()
            var index = 0
            while (index < maps.size && maps[index] !== map) index++
            if (index == maps.size) {
                maps += map
                if (index == weights.size) weights = weights.copyOf(index * 2)
            }
            weights[index] += wx[x] * wy[y] * wz[z]
        }
        return maps.mapIndexed { index, map -> map to weights[index] }
    }

    private fun weightsDouble(f: Double) = DoubleArray(6) { PAIRS[it * 2] + f * (PAIRS[it * 2 + 1] - PAIRS[it * 2]) }

    /** Weighted biome attribute maps in first-encounter order (rendering/sky, rule 3). */
    fun sources(position: Vec3d, biomes: BiomeAttributes): Map<AttributeMap, Float> {
        val result = LinkedHashMap<AttributeMap, Float>()
        for ((map, weight) in sampleSources(position, biomes)) {
            result[map] = (result[map] ?: 0.0f) + weight.toFloat()
        }
        return result
    }

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> blend(attribute: EnvironmentAttribute<T>, base: T, sources: List<Pair<AttributeMap, Double>>): T {
        if (sources.isEmpty()) return base
        if (sources.size == 1) return (sources[0].first[attribute]?.apply(base) ?: base) as T
        var result: T? = null
        var sum = 0.0
        for ((map, weight) in sources) {
            val value = (map[attribute]?.apply(base) ?: base) as T
            sum += weight
            result = if (result == null || sum == 0.0) value else attribute.kind.lerp((weight / sum).toFloat(), result, value)
        }
        return result ?: base
    }

    fun <T : Any> blend(attribute: EnvironmentAttribute<T>, base: T, sources: Map<AttributeMap, Float>): T {
        return blend(attribute, base, sources.entries.map { (map, weight) -> map to weight.toDouble() })
    }

    fun <T : Any> evaluate(
        attribute: EnvironmentAttribute<T>,
        input: EnvironmentInput,
        position: Vec3d?,
        spatial: Boolean = true,
        cachedSources: List<Pair<AttributeMap, Double>>? = null,
    ): T = evaluate(attribute, input, position, spatial, cachedSources, null)

    /** Evaluates [attribute] and records its contributing layers in evaluation order. */
    fun <T : Any> trace(
        attribute: EnvironmentAttribute<T>,
        input: EnvironmentInput,
        position: Vec3d?,
        spatial: Boolean = true,
        cachedSources: List<Pair<AttributeMap, Double>>? = null,
    ): EnvironmentTrace<T> {
        val layers = mutableListOf<EnvironmentLayer>()
        val result = evaluate(attribute, input, position, spatial, cachedSources, layers)
        return EnvironmentTrace(attribute, layers, result)
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> evaluate(
        attribute: EnvironmentAttribute<T>,
        input: EnvironmentInput,
        position: Vec3d?,
        spatial: Boolean,
        cachedSources: List<Pair<AttributeMap, Double>>?,
        trace: MutableList<EnvironmentLayer>?,
    ): T {
        var value = attribute.default
        trace?.add(EnvironmentLayer("Default", value = value))
        val switches = input.disabled[attribute]?.let { Switches(it) }
        input.dimension.attributes[attribute]?.takeIf { switches == null || switches.next() }?.let {
            value = it.apply(value) as T
            trace?.add(EnvironmentLayer("Dimension", it, value))
        }
        val biomes = input.biomes
        if (biomes != null && hasBiomeLayer(attribute, input) && (switches == null || switches.next()) && position != null) {
            if (spatial && attribute.spatial) {
                val sources = cachedSources ?: sampleSources(position, biomes)
                value = blend(attribute, value, sources)
                if (trace != null) {
                    val total = sources.sumOf { it.second }
                    val contributors = sources.mapNotNull { (map, weight) -> map[attribute]?.takeIf { weight > 0.0 }?.let { it to weight / total } }
                    if (contributors.isNotEmpty()) trace += EnvironmentLayer("Biome", value = value, sources = contributors)
                }
            } else {
                val modifier = biomes(floor(position.x).toInt(), floor(position.y).toInt(), floor(position.z).toInt())?.get(attribute)
                if (modifier != null) {
                    value = modifier.apply(value) as T
                    trace?.add(EnvironmentLayer("Biome", modifier, value))
                }
            }
        }
        for (timeline in input.dimension.timelines) {
            if (switches != null && attribute in timeline && !switches.next()) continue
            val time = input.clocks?.invoke(timeline.clock) ?: input.clock
            timeline.modifier(attribute, time)?.let {
                value = it.apply(value) as T
                trace?.add(EnvironmentLayer("Timeline (${timeline.identifier})", it, value))
            }
        }
        val enabled = if (switches == null) null else fun() = switches.next()
        if (input.weather) {
            value = if (trace == null) {
                WeatherLayers.weather(attribute, value, input.rain, input.thunder, enabled = enabled)
            } else {
                WeatherLayers.weather(attribute, value, input.rain, input.thunder, enabled) { name, modifier, result -> trace += EnvironmentLayer("Weather ($name)", modifier, result) }
            }
        }
        if (input.flash && (switches == null || !WeatherLayers.flashes(attribute) || switches.next())) {
            val before = value
            value = WeatherLayers.flash(attribute, value)
            if (trace != null && value != before) trace += EnvironmentLayer("Flash", value = value, detail = "lightning flash")
        }
        val clamped = attribute.kind.clamp(value)
        if (trace != null && clamped != value) trace += EnvironmentLayer("Clamp", value = clamped)
        return clamped
    }

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> interpolate(attribute: EnvironmentAttribute<T>, partial: Float, previous: T, current: T): T = when (attribute.kind) {
        AttributeKind.Angle -> AttributeKind.Angle.wrapped(partial, previous as Float, current as Float) as T
        else -> if (attribute.kind.interpolates) attribute.kind.lerp(partial, previous, current) else current
    }
}

/** Per-attribute samples of the previous and the current client tick (rendering/sky, rule 2). */
class EnvironmentSampler(private val evaluate: (EnvironmentAttribute<*>) -> Any) {
    private class Entry(var previous: Any, var current: Any, var tick: Long)

    private val entries = HashMap<EnvironmentAttribute<*>, Entry>()
    private var unsampled = false
    var tick = 0L
        private set

    @Synchronized
    fun tick() {
        unsampled = false
        entries.values.removeIf { it.tick < tick }
        tick++
    }

    /** Drops all samples: the attributes have their default values until the next [tick]. */
    @Synchronized
    fun reset() {
        entries.clear()
        unsampled = true
    }

    @Synchronized
    @Suppress("UNCHECKED_CAST")
    fun <T : Any> current(attribute: EnvironmentAttribute<T>): T = if (unsampled) attribute.default else entry(attribute).current as T

    /** The current value from the last sample of [attribute] without sampling again, or null if it was never sampled. */
    @Synchronized
    @Suppress("UNCHECKED_CAST")
    fun <T : Any> cached(attribute: EnvironmentAttribute<T>): T? = entries[attribute]?.current as T?

    @Synchronized
    @Suppress("UNCHECKED_CAST")
    operator fun <T : Any> get(attribute: EnvironmentAttribute<T>, partial: Float): T {
        if (unsampled) return attribute.default
        val entry = entry(attribute)
        return Environment.interpolate(attribute, partial, entry.previous as T, entry.current as T)
    }

    private fun entry(attribute: EnvironmentAttribute<*>): Entry {
        val entry = entries[attribute]
        if (entry != null && entry.tick == tick) return entry
        val value = evaluate(attribute)
        if (entry == null || entry.tick < tick - 1) return Entry(value, value, tick).also { entries[attribute] = it }
        entry.previous = entry.current
        entry.current = value
        entry.tick = tick
        return entry
    }
}

/** Integer sky darkening from the sky light level attribute (rendering/sky, rule 58). */
fun skyDarkening(skyLightLevel: Float) = floor(15.0f - skyLightLevel.coerceIn(0.0f, 15.0f)).toInt()
