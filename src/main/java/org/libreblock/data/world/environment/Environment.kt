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

/** The inputs of one attribute evaluation: dimension, biomes, clocks, weather and flash (rendering/sky, rules 1 to 6). */
class EnvironmentInput(
    val dimension: DimensionEnvironment,
    val dimensionKey: ResourceLocation?,
    val hasSkyLight: Boolean = true,
    val biomes: ((x: Int, y: Int, z: Int) -> AttributeMap?)? = null,
    val supplied: Set<EnvironmentAttribute<*>> = emptySet(),
    val clock: Long = 0L,
    val rain: Float = 0.0f,
    val thunder: Float = 0.0f,
    val flash: Boolean = false,
    val clocks: ((ResourceLocation) -> Long)? = null,
) {
    val weather get() = hasSkyLight && !dimension.hasCeiling && dimensionKey != DimensionEnvironment.END
}

object Environment {

    /** One-dimensional Gaussian tap weights for offsets -2 to +3 at fraction [f]. */
    fun weights(f: Float) = FloatArray(6) { PAIRS[it * 2] + f * (PAIRS[it * 2 + 1] - PAIRS[it * 2]) }

    private val PAIRS = floatArrayOf(1.0f, 0.0f, 4.0f, 1.0f, 6.0f, 4.0f, 4.0f, 6.0f, 1.0f, 4.0f, 0.0f, 1.0f)

    private class IdentityKey(val map: AttributeMap) {
        override fun equals(other: Any?) = other is IdentityKey && map === other.map
        override fun hashCode() = System.identityHashCode(map)
    }

    /** Weighted biome attribute maps grouped by map identity in first-encounter order (world/biome-blending 6.3). */
    fun sampleSources(position: Vec3d, biomes: (Int, Int, Int) -> AttributeMap?): List<Pair<AttributeMap, Double>> {
        val sx = position.x * 0.25 - 0.5
        val sy = position.y * 0.25 - 0.5
        val sz = position.z * 0.25 - 0.5
        val ix = floor(sx).toInt()
        val iy = floor(sy).toInt()
        val iz = floor(sz).toInt()
        val wx = weightsDouble(sx - ix)
        val wy = weightsDouble(sy - iy)
        val wz = weightsDouble(sz - iz)
        val result = LinkedHashMap<IdentityKey, Double>()
        for (z in 0 until 6) for (x in 0 until 6) for (y in 0 until 6) {
            val qx = ix + x - 2
            val qy = iy + y - 2
            val qz = iz + z - 2
            val map = biomes(4 * qx + 2, 4 * qy + 2, 4 * qz + 2) ?: emptyMap()
            val key = IdentityKey(map)
            result[key] = (result[key] ?: 0.0) + wx[x] * wy[y] * wz[z]
        }
        return result.entries.map { (k, w) -> k.map to w }
    }

    private fun weightsDouble(f: Double) = DoubleArray(6) { PAIRS[it * 2] + f * (PAIRS[it * 2 + 1] - PAIRS[it * 2]) }

    /** Weighted biome attribute maps in first-encounter order (rendering/sky, rule 3). */
    fun sources(position: Vec3d, biomes: (Int, Int, Int) -> AttributeMap?): Map<AttributeMap, Float> {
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

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> evaluate(
        attribute: EnvironmentAttribute<T>,
        input: EnvironmentInput,
        position: Vec3d?,
        spatial: Boolean = true,
        cachedSources: List<Pair<AttributeMap, Double>>? = null,
    ): T {
        var value = attribute.default
        input.dimension.attributes[attribute]?.let { value = it.apply(value) as T }
        val biomes = input.biomes
        if (attribute.positional && position != null && biomes != null && attribute in input.supplied) {
            value = if (spatial && attribute.spatial) {
                blend(attribute, value, cachedSources ?: sampleSources(position, biomes))
            } else {
                val map = biomes(floor(position.x).toInt(), floor(position.y).toInt(), floor(position.z).toInt())
                (map?.get(attribute)?.apply(value) ?: value) as T
            }
        }
        for (timeline in input.dimension.timelines) {
            val time = input.clocks?.invoke(timeline.clock) ?: input.clock
            timeline.modifier(attribute, time)?.let { value = it.apply(value) as T }
        }
        if (input.weather) value = WeatherLayers.weather(attribute, value, input.rain, input.thunder)
        if (input.flash) value = WeatherLayers.flash(attribute, value)
        return attribute.kind.clamp(value)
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
    private var invalidated = false
    var tick = 0L
        private set

    @Synchronized
    fun tick() {
        if (invalidated) {
            invalidated = false
            entries.clear()
        } else {
            val iterator = entries.entries.iterator()
            while (iterator.hasNext()) {
                if (iterator.next().value.tick < tick) iterator.remove()
            }
        }
        tick++
    }

    /** Keeps the current samples until the next [tick], which drops them all so every attribute is sampled afresh. */
    @Synchronized
    fun invalidate() {
        invalidated = true
    }

    @Synchronized
    @Suppress("UNCHECKED_CAST")
    fun <T : Any> current(attribute: EnvironmentAttribute<T>): T = entry(attribute).current as T

    /** The current value from the last sample of [attribute] without sampling again, or null if it was never sampled. */
    @Synchronized
    @Suppress("UNCHECKED_CAST")
    fun <T : Any> cached(attribute: EnvironmentAttribute<T>): T? = entries[attribute]?.current as T?

    @Synchronized
    @Suppress("UNCHECKED_CAST")
    operator fun <T : Any> get(attribute: EnvironmentAttribute<T>, partial: Float): T {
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
