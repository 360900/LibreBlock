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


package org.libreblock.gui.rendering.entities.model.code

import org.libreblock.data.entities.entities.animation.AnimationState as TrackerState
import kotlin.math.min

/**
 * A keyframe animation of rendering/entity-models, parsed from the spec table notation
 * `` `part` channel time:(x,y,z)I; ... `` with rotations in degrees, positions in pixels and scale factors.
 */
class KeyframeAnimation(val length: Float, val looping: Boolean, val channels: List<Channel>) {

    enum class Target { ROTATION, POSITION, SCALE }

    class Keyframe(val time: Float, val value: FloatArray, val catmull: Boolean)

    class Channel(val part: String, val target: Target, val keyframes: List<Keyframe>) {

        fun sample(time: Float): FloatArray {
            val end = keyframes.indexOfFirst { it.time >= time }
            if (end < 0 || keyframes.size == 1) return keyframes.last().value
            if (end == 0) return keyframes[0].value
            val a = keyframes[end - 1]
            val b = keyframes[end]
            val fraction = ((time - a.time) / (b.time - a.time)).coerceIn(0.0f, 1.0f)
            if (!b.catmull) return FloatArray(3) { a.value[it] + (b.value[it] - a.value[it]) * fraction }
            val p0 = keyframes[maxOf(0, end - 2)].value
            val p3 = keyframes[min(keyframes.size - 1, end + 1)].value
            return FloatArray(3) { catmullRom(fraction, p0[it], a.value[it], b.value[it], p3[it]) }
        }
    }

    /** Samples every channel at [time] seconds (wrapped by the length when looping) and adds it to [pose]. */
    fun apply(pose: ModelPose, time: Float, amplitude: Float = 1.0f) {
        val time = if (looping && length > 0.0f) time % length else time
        for (channel in channels) {
            val part = pose.getOrNull(channel.part) ?: continue
            val value = channel.sample(time)
            when (channel.target) {
                Target.ROTATION -> {
                    part.pitch += Math.toRadians(value[0].toDouble()).toFloat() * amplitude
                    part.yaw += Math.toRadians(value[1].toDouble()).toFloat() * amplitude
                    part.roll += Math.toRadians(value[2].toDouble()).toFloat() * amplitude
                }

                Target.POSITION -> {
                    part.x += value[0] * amplitude
                    part.y -= value[1] * amplitude
                    part.z += value[2] * amplitude
                }

                Target.SCALE -> {
                    part.sx += (value[0] - 1.0f) * amplitude
                    part.sy += (value[1] - 1.0f) * amplitude
                    part.sz += (value[2] - 1.0f) * amplitude
                }
            }
        }
    }

    /** A state-driven play: nothing unless [state] is started. */
    fun apply(pose: ModelPose, state: AnimationState, age: Float) {
        if (!state.started) return
        apply(pose, elapsed(age, state.start))
    }

    /** A play driven by an entity's keyframe state tracker (entity/mob-client-ticks, Notation). */
    fun apply(pose: ModelPose, state: TrackerState, age: Float) {
        if (!state.started) return
        apply(pose, state.elapsed(age) / 1000.0f)
    }

    /** A walk-driven play at truncate(walk position × 50 × maximum speed) milliseconds with amplitude min(1, speed × scale factor). */
    fun walk(pose: ModelPose, position: Float, speed: Float, maximum: Float, factor: Float) {
        apply(pose, (position * 50.0f * maximum).toLong() / 1000.0f, min(1.0f, speed * factor))
    }

    companion object {
        private val TOKEN = Regex("`([^`]+)`|\\b(rotation|position|scale)\\b|(?:(-?[0-9.]+):)?\\((-?[0-9.]+),(-?[0-9.]+),(-?[0-9.]+)\\)([LC])")

        fun catmullRom(f: Float, p0: Float, p1: Float, p2: Float, p3: Float) =
            0.5f * (2 * p1 + (p2 - p0) * f + (2 * p0 - 5 * p1 + 4 * p2 - p3) * f * f + (3 * p1 - p0 - 3 * p2 + p3) * f * f * f)

        /** Elapsed seconds of a state started at tick [start]: (age − start) × 50 truncated to whole milliseconds. */
        fun elapsed(age: Float, start: Float) = ((age - start) * 50.0f).toLong() / 1000.0f

        fun parse(length: Float, looping: Boolean, table: String): KeyframeAnimation {
            val channels = LinkedHashMap<Pair<String, Target>, MutableList<Keyframe>>()
            var part: String? = null
            var target: Target? = null
            for (match in TOKEN.findAll(table.replace('−', '-').replace(" ", " "))) {
                val groups = match.groupValues
                when {
                    groups[1].isNotEmpty() -> part = groups[1].replace(' ', '_')
                    groups[2].isNotEmpty() -> target = Target.valueOf(groups[2].uppercase())
                    else -> {
                        val key = Pair(part ?: throw IllegalArgumentException("No part"), target ?: throw IllegalArgumentException("No channel"))
                        val time = groups[3].ifEmpty { "0" }.toFloat()
                        channels.getOrPut(key) { ArrayList() } += Keyframe(time, floatArrayOf(groups[4].toFloat(), groups[5].toFloat(), groups[6].toFloat()), groups[7] == "C")
                    }
                }
            }
            return KeyframeAnimation(length, looping, channels.map { (key, frames) -> Channel(key.first, key.second, frames) })
        }
    }
}

/** The start tick of a state-driven animation, or NaN while stopped. */
class AnimationState {
    var start = Float.NaN
        private set
    val started get() = !start.isNaN()

    fun start(age: Float) {
        start = age
    }

    fun stop() {
        start = Float.NaN
    }

    /** Starts at [age] when [running] and not yet started; stops when not [running]. */
    fun animateWhen(running: Boolean, age: Float) {
        if (!running) stop() else if (!started) start(age)
    }
}
