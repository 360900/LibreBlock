/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.config.options

import org.libreblock.config.DebugOptions
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** Constants and formulas of ui/options-video. */
object OptionsSpec {
    const val LARGE_HEAP = 1_000_000_000L
    const val SLIDER_DELAY_MS = 600L
    const val UNLIMITED_FPS = 260
    const val IDLE_FPS = 10
    const val SHALLOW_IDLE_FPS = 30
    const val MENU_FPS = 60
    const val SHALLOW_IDLE_MS = 60_000L
    const val DEEP_IDLE_MS = 600_000L
    const val NEARBY_SYNC_DISTANCE2 = 768.0
    const val FADE_ENTITY_CUTOFF = 0.3f
    const val PARTICLE_LIMIT_DISTANCE2 = 1024.0
    const val AUDIO_DEVICE_PREFIX = "OpenAL Soft on "

    fun maxDistance(maxHeap: Long) = if (maxHeap >= LARGE_HEAP) 32 else 16

    fun simulationMinDistance(lowSimulationDistance: Boolean = DebugOptions.LOW_SIMULATION_DISTANCE) = if (lowSimulationDistance) 2 else 5

    /** Slider position of integer [value] in `[min, max]`. */
    fun sliderPosition(value: Int, min: Int, max: Int): Double = when (value) {
        min -> 0.0
        max -> 1.0
        else -> (value + 0.5 - min) / (max + 1.0 - min)
    }

    /** Integer at slider [position] in `[min, max]`. */
    fun sliderValue(position: Double, min: Int, max: Int): Int {
        val clamped = if (position >= 1.0) 0.99999f.toDouble() else position
        return floor(min + clamped * (max + 1.0 - min)).toInt()
    }

    fun encodeFov(fov: Int) = (fov - 70.0) / 40.0
    fun decodeFov(stored: Double) = (stored * 40.0 + 70.0).toInt()

    /** Quadratic sliders of FOV effect scale and darkness effect scale. */
    fun quadraticValue(slider: Double) = slider * slider
    fun quadraticSlider(value: Double) = kotlin.math.sqrt(value)

    fun effectiveRenderDistance(client: Int, server: Int) = if (server > 0) minOf(client, server) else client

    fun entityViewScale(effectiveDistance: Int, scale: Double) = (effectiveDistance / 8.0).coerceIn(1.0, 2.5) * scale

    fun entityVisible(distance2: Double, size: Double, viewScale: Double): Boolean {
        val edge = if (size.isNaN()) 1.0 else size
        val max = edge * 64.0 * viewScale
        return distance2 < max * max
    }

    fun effectiveMipmaps(configured: Int, smallestDimension: Int, smallestLowestBit: Int): Int {
        val limit = minOf(smallestDimension, smallestLowestBit)
        return minOf(configured, 31 - Integer.numberOfLeadingZeros(limit))
    }

    fun effectiveAnisotropy(bit: Int, gpuMax: Float) = minOf((1 shl bit).toFloat(), gpuMax)

    fun fadeDuration(seconds: Double) = floor(seconds * 1000.0).toLong()

    fun fadeVisibility(elapsed: Long, duration: Long) = if (elapsed >= duration) 1.0f else elapsed.toFloat() / duration

    fun fadeHidesEntities(visibility: Float) = visibility < FADE_ENTITY_CUTOFF

    /** Whether a dirty section compiles on the render thread for chunk update priority [mode]. */
    fun compileSynchronously(mode: Int, playerModified: Boolean, distance2: Double) = when (mode) {
        1 -> playerModified
        2 -> playerModified || distance2 < NEARBY_SYNC_DISTANCE2
        else -> false
    }

    /** Rain splash particles per tick for weather [radius], [rain] level and particle [status]. */
    fun rainSplashes(radius: Int, rain: Float, status: Int): Int {
        val side = 2 * radius + 1
        val base = floor(0.225 * side * side * rain * rain).toInt()
        return when (status) {
            0 -> base
            1 -> base / 2
            else -> 0
        }
    }

    /** The particle status a world particle spawns with; [random] draws an integer in `[0, bound)`. */
    fun particleStatus(configured: Int, alwaysShow: Boolean, random: (Int) -> Int): Int {
        var status = configured
        if (alwaysShow && status == 2 && random(10) == 0) status = 1
        if (status == 1 && random(3) == 0) status = 2
        return status
    }

    fun particleSpawns(status: Int, distance2: Double, overrideLimiter: Boolean) = overrideLimiter || (distance2 <= PARTICLE_LIMIT_DISTANCE2 && status != 2)

    /** Effective framerate cap; at [UNLIMITED_FPS] or more the pacer does not throttle. */
    fun framerateLimit(cap: Int, afk: Boolean, minimized: Boolean, idle: Long, level: Boolean, screen: Boolean): Int = when {
        minimized -> IDLE_FPS
        afk && idle > DEEP_IDLE_MS -> IDLE_FPS
        afk && idle > SHALLOW_IDLE_MS -> minOf(cap, SHALLOW_IDLE_FPS)
        !level && screen -> MENU_FPS
        else -> cap
    }

    fun heavyThrottled(afk: Boolean, minimized: Boolean, idle: Long) = minimized || (afk && idle > DEEP_IDLE_MS)

    fun volume(category: Float, master: Float, isMaster: Boolean) = if (isMaster) master else category * master

    fun chatDelayMs(seconds: Double) = floor(seconds * 1000.0).toLong()

    /** Mouse turn multiplier: `f = s × 0.6f + 0.2f`, cubed, times 8 unless scoping. */
    fun mouseTurn(sensitivity: Double, spyglass: Boolean): Double {
        val f = sensitivity * 0.6f.toDouble() + 0.2f.toDouble()
        val m = f * f * f
        return if (spyglass) m else m * 8.0
    }

    fun wheelSensitivity(index: Int) = 10.0.pow(index / 100.0)

    fun wheelIndex(value: Double): Int {
        val logarithm = log10(value) * 100.0
        val index = floor(logarithm).toInt()
        if (!logarithm.isFinite()) return index

        // log10 can round across an integer boundary. Compare with the actual stored steps
        // so an exact step stays put and values just below it still round down.
        return when {
            value < wheelSensitivity(index) -> index - 1
            value >= wheelSensitivity(index + 1) -> index + 1
            else -> index
        }
    }

    fun scroll(offset: Double, discrete: Boolean, sensitivity: Double) = (if (discrete) Math.signum(offset) else offset) * sensitivity

    /** Debug overlay rescale is used only when `0 < debug < standard`. */
    fun debugRescales(debug: Int, standard: Int) = debug in 1 until standard

    /** GUI scale after a Control+wheel step on Video Settings, or null when it does not apply. */
    fun guiScaleStep(current: Int, auto: Int, sign: Int): Int? {
        val next = (if (current == 0) auto + 1 else current) + sign
        return if (next != 0 && next in 1..auto) next else null
    }

    /** The initial window size with the override applied when both dimensions are positive. */
    fun windowSize(width: Int, height: Int, overrideWidth: Int, overrideHeight: Int): Pair<Int, Int> {
        val override = overrideWidth > 0 && overrideHeight > 0
        return Pair(maxOf(320, if (override) overrideWidth else width), maxOf(240, if (override) overrideHeight else height))
    }

    /** The launch fullscreen flag or the fullscreen option, both dropped after a startup that did not finish cleanly. */
    fun startsFullscreen(launch: Boolean, option: Boolean, clean: Boolean) = clean && (launch || option)

    fun backendOrder(preferred: String) = if (preferred == "opengl") listOf("opengl", "vulkan") else listOf("vulkan", "opengl")

    /** Present modes requested for [vsync], first supported wins. */
    fun presentModes(vsync: Boolean) = if (vsync) listOf("FIFO") else listOf("IMMEDIATE", "MAILBOX", "FIFO")

    fun audioDeviceLabel(name: String) = name.removePrefix(AUDIO_DEVICE_PREFIX)
    fun resolveAudioDevice(stored: String, available: Collection<String>) = if (stored.isEmpty() || stored in available) stored else ""

    fun ctrlClickEmulatesRightClick(option: Boolean, mac: Boolean, controlDown: Boolean) = option && mac && controlDown

    fun skinMask(cape: Boolean, jacket: Boolean, leftSleeve: Boolean, rightSleeve: Boolean, leftPants: Boolean, rightPants: Boolean, hat: Boolean): Int {
        var mask = 0
        for ((index, part) in booleanArrayOf(cape, jacket, leftSleeve, rightSleeve, leftPants, rightPants, hat).withIndex()) if (part) mask = mask or (1 shl index)
        return mask
    }

    fun subtitleDurationMs(multiplier: Double) = 3000.0 * multiplier
    fun heldItemTicks(multiplier: Double) = floor(40.0 * multiplier).toInt()

    /** Enchantment glint U and V offsets after [millis] at glint [speed]. */
    fun glintOffsets(millis: Long, speed: Double): Pair<Double, Double> {
        val time = floor(millis * speed * 8.0).toLong()
        return Pair(-(time % 110_000L) / 110_000.0, (time % 30_000L) / 30_000.0)
    }

    /** Next song delay in ticks without situational music. */
    fun musicDelay(frequency: String) = when (frequency) {
        "FREQUENT" -> 12_000
        "CONSTANT" -> 0
        else -> 24_000
    }

    /** Next song delay in ticks with situational music: [random] draws inclusive between its bounds. */
    fun musicDelay(frequency: String, minDelay: Int, maxDelay: Int, random: (Int, Int) -> Int): Int {
        if (frequency == "CONSTANT") return 100
        val cap = musicDelay(frequency)
        return random(minOf(minDelay, cap), minOf(maxDelay, cap))
    }

    data class Preset(
        val biomeBlendRadius: Int, val renderDistance: Int, val prioritizeChunkUpdates: Int, val simulationDistance: Int,
        val smoothLighting: Boolean, val clouds: String, val particles: Int, val mipmapLevels: Int, val entityShadows: Boolean,
        val entityDistanceScaling: Double, val menuBackgroundBlurriness: Int, val cloudRange: Int, val cutoutLeaves: Boolean,
        val improvedFog: Boolean, val improvedTransparency: Boolean, val weatherRadius: Int, val maxAnisotropyBit: Int, val textureFiltering: Int,
    )

    fun preset(name: String, anisotropyQuirk: Boolean = false): Preset? = when (name) {
        GameOptions.FAST -> Preset(1, 8, 0, 6, false, "fast", 1, 2, false, 0.75, 2, 32, false, false, false, 5, 1, 0)
        GameOptions.FANCY -> Preset(2, 16, 1, 12, true, "true", 0, 4, true, 1.0, 5, 64, true, true, false, 10, 1, 1)
        GameOptions.FABULOUS -> Preset(2, 32, 1, 12, true, "true", 0, 4, true, 1.25, 5, 128, true, true, true, 10, 2, if (anisotropyQuirk) 1 else 2)
        else -> null
    }
}
