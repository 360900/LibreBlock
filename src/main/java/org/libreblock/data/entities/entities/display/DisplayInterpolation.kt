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

package org.libreblock.data.entities.entities.display

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import kotlin.math.acos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/** A display transformation: translation × left rotation × scale × right rotation (quaternions x, y, z, w), as in rendering/items behavior 17. */
data class DisplayTransformation(
    val translation: Vec3f = Vec3f(0.0f),
    val left: Vec4f = IDENTITY,
    val scale: Vec3f = Vec3f(1.0f),
    val right: Vec4f = IDENTITY,
) {

    /** protocol/entity-metadata display interpolation 7: translation and scale linearly, both rotations spherically. */
    fun interpolate(target: DisplayTransformation, progress: Float) = DisplayTransformation(
        lerp(progress, translation, target.translation),
        slerp(progress, left, target.left),
        lerp(progress, scale, target.scale),
        slerp(progress, right, target.right),
    )

    companion object {
        val IDENTITY = Vec4f(0.0f, 0.0f, 0.0f, 1.0f)

        fun lerp(t: Float, a: Float, b: Float) = a + t * (b - a)
        fun lerp(t: Float, a: Vec3f, b: Vec3f) = Vec3f(lerp(t, a.x, b.x), lerp(t, a.y, b.y), lerp(t, a.z, b.z))

        /** Spherical linear interpolation of two quaternions along the shorter arc; nearly parallel ones blend linearly and are renormalized. */
        fun slerp(t: Float, a: Vec4f, b: Vec4f): Vec4f {
            var dot = a.x * b.x + a.y * b.y + a.z * b.z + a.w * b.w
            val sign = if (dot < 0.0f) -1.0f else 1.0f
            dot *= sign
            val wa: Float
            val wb: Float
            if (dot > 0.9995f) {
                wa = 1.0f - t
                wb = t * sign
            } else {
                val theta = acos(dot.coerceAtMost(1.0f))
                val s = sin(theta)
                wa = sin((1.0f - t) * theta) / s
                wb = sin(t * theta) / s * sign
            }
            val x = a.x * wa + b.x * wb
            val y = a.y * wa + b.y * wb
            val z = a.z * wa + b.z * wb
            val w = a.w * wa + b.w * wb
            val length = sqrt(x * x + y * y + z * z + w * w)
            if (length == 0.0f) return IDENTITY
            return Vec4f(x / length, y / length, z / length, w / length)
        }
    }
}

/** The shown state of a display: transformation, shadow radius and strength, text opacity (signed byte), background colour (ARGB), billboard and brightness. */
data class DisplayState(
    val transformation: DisplayTransformation = DisplayTransformation(),
    val shadowRadius: Float = 0.0f,
    val shadowStrength: Float = 1.0f,
    val textOpacity: Int = -1,
    val background: Int = 0x40000000,
    val billboard: Int = 0,
    val brightness: Int = -1,
) {

    /** Interpolates the state; billboard and brightness switch at once. */
    fun interpolate(target: DisplayState, progress: Float) = DisplayState(
        transformation.interpolate(target.transformation, progress),
        DisplayTransformation.lerp(progress, shadowRadius, target.shadowRadius),
        DisplayTransformation.lerp(progress, shadowStrength, target.shadowStrength),
        integer(progress, textOpacity, target.textOpacity).toByte().toInt(),
        color(progress, background, target.background),
        target.billboard,
        target.brightness,
    )

    companion object {
        /** a + floor(progress × (b − a)). */
        fun integer(progress: Float, a: Int, b: Int) = a + floor(progress * (b - a)).toInt()

        /** Per channel, alpha included, with [integer]. */
        fun color(progress: Float, a: Int, b: Int): Int {
            var result = 0
            for (shift in 0 until 32 step 8) {
                result = result or ((integer(progress, (a ushr shift) and 0xFF, (b ushr shift) and 0xFF) and 0xFF) shl shift)
            }
            return result
        }
    }
}

/** protocol/entity-metadata display interpolation 1 to 6, driven by the display's own tick counter. */
class DisplayInterpolation {
    @Volatile var startChanged = false
    @Volatile var durationChanged = false
    @Volatile var stateChanged = false

    var start = Int.MIN_VALUE
        private set
    var duration = 0
        private set

    @Volatile var previous: DisplayState? = null
        private set
    @Volatile var current: DisplayState? = null
        private set

    /** The progress of the last [shown] call. */
    @Volatile var lastProgress = 1.0f
        private set

    /** One client tick at tick counter [ticks]; [delay] and [duration] are the received indices 8 and 9, [state] builds the received values. */
    fun tick(ticks: Int, delay: Int, duration: Int, state: () -> DisplayState) {
        if (startChanged) {
            startChanged = false
            start = ticks + delay
        }
        if (durationChanged) {
            durationChanged = false
            this.duration = duration
        }
        val current = this.current
        if (!stateChanged && current != null) return
        stateChanged = false
        val next = state()
        if (this.duration <= 0 || current == null) {
            this.previous = next
        } else {
            this.previous = this.previous?.interpolate(current, lastProgress) ?: current
        }
        this.current = next
    }

    /** Progress = clamp((ticks − start + partial) / duration, 0, 1); 1 for a duration of 0 or less. */
    fun progress(ticks: Int, partial: Float) = progress(ticks, start, duration, partial)

    /** The state shown at [progress], remembered as the last computed progress; null without a render state. */
    fun shown(progress: Float): DisplayState? {
        val current = this.current ?: return null
        lastProgress = progress
        return previous?.interpolate(current, progress) ?: current
    }

    companion object {
        fun progress(ticks: Int, start: Int, duration: Int, partial: Float): Float {
            if (duration <= 0) return 1.0f
            return ((ticks.toDouble() - start.toDouble() + partial) / duration).coerceIn(0.0, 1.0).toFloat()
        }
    }
}
