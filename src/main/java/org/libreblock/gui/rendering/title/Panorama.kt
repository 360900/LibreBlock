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

package org.libreblock.gui.rendering.title

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** The title panorama cube (spec ui/screens statement 17): spin state shared by every screen and the projection of its faces. */
object Panorama {
    const val FOV = 85.0f
    const val NEAR = 0.05f
    const val PITCH = 10.0f
    const val SPEED = 0.1f
    private const val STEPS = 16

    var spin = 0.0f
        private set
    private var last = -1L

    /** Holds the spin while the accessibility onboarding screen is open, until a title screen opens (other/gaps-6 statement 23). */
    @Volatile
    var stopped = false

    /** Advances the spin by the real time since the last call, once per frame whoever draws; frame gaps over 7 ticks count as half a tick (spec ui/title-loading statement 4). */
    fun update(nanos: Long, speed: Float = 1.0f) {
        val millis = nanos / 1_000_000L
        if (last >= 0 && millis > last && !stopped) advance(TitleSpec.realTimeDelta(millis - last), speed)
        last = millis
    }

    /** Adds real-time [deltaTicks] times [speed] times 0.1 degrees, wrapped into -180..180. */
    fun advance(deltaTicks: Float, speed: Float) {
        spin = wrap(spin + deltaTicks * speed * SPEED)
    }

    fun wrap(degrees: Float): Float {
        var value = degrees % 360.0f
        if (value >= 180.0f) value -= 360.0f
        if (value < -180.0f) value += 360.0f
        return value
    }

    /** File suffix of each cube face: the view's X-axis inversion puts cubemap layer +Z (`_0`) in front, +X (`_1`) right, -Z (`_2`) behind, -X (`_3`) left, -Y (`_4`) on top and +Y (`_5`) below. */
    fun suffix(face: Int) = face

    /** Cube point of face [face] at texture coordinates (u, v): 0 front (-Z), 1 right, 2 back, 3 left, 4 top, 5 bottom. */
    fun point(face: Int, u: Float, v: Float): FloatArray {
        val a = 2.0f * u - 1.0f
        val b = 1.0f - 2.0f * v
        return when (face) {
            0 -> floatArrayOf(a, b, -1.0f)
            1 -> floatArrayOf(1.0f, b, a)
            2 -> floatArrayOf(-a, b, 1.0f)
            3 -> floatArrayOf(-1.0f, b, -a)
            4 -> floatArrayOf(a, 1.0f, b)
            else -> floatArrayOf(a, -1.0f, -b)
        }
    }

    /** Projects a cube point to normalized device coordinates, null behind the near plane. */
    fun project(point: FloatArray, aspect: Float, spin: Float = this.spin): FloatArray? {
        val yaw = Math.toRadians(-spin.toDouble())
        val pitch = Math.toRadians(PITCH.toDouble())
        val x1 = (point[0] * cos(yaw) + point[2] * sin(yaw)).toFloat()
        val z1 = (-point[0] * sin(yaw) + point[2] * cos(yaw)).toFloat()
        val y2 = (point[1] * cos(pitch) - z1 * sin(pitch)).toFloat()
        val z2 = (point[1] * sin(pitch) + z1 * cos(pitch)).toFloat()
        if (z2 > -NEAR) return null
        val f = 1.0f / tan(Math.toRadians(FOV / 2.0).toFloat())
        return floatArrayOf(x1 / -z2 * f / aspect, y2 / -z2 * f)
    }

    /** The visible sub-quads of a face: per corner x, y (device coordinates), u, v. */
    fun face(face: Int, aspect: Float): List<FloatArray> {
        val quads = ArrayList<FloatArray>()
        for (i in 0 until STEPS) for (j in 0 until STEPS) {
            val quad = FloatArray(16)
            var visible = true
            for ((corner, offset) in CORNERS.withIndex()) {
                val u = (i + offset.first) / STEPS.toFloat()
                val v = (j + offset.second) / STEPS.toFloat()
                val projected = project(point(face, u, v), aspect)
                if (projected == null) {
                    visible = false
                    break
                }
                quad[corner * 4] = projected[0]
                quad[corner * 4 + 1] = projected[1]
                quad[corner * 4 + 2] = u
                quad[corner * 4 + 3] = v
            }
            if (visible) quads += quad
        }
        return quads
    }

    private val CORNERS = listOf(0 to 0, 1 to 0, 1 to 1, 0 to 1)
}
