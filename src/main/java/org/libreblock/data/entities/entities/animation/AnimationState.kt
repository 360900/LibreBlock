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

package org.libreblock.data.entities.entities.animation

/** Keyframe state tracker (entity/mob-client-ticks, Notation). */
class AnimationState {
    var start = STOPPED
        private set
    val started: Boolean get() = start != STOPPED

    fun start(age: Int) {
        start = age
    }

    fun startIfStopped(age: Int) {
        if (!started) start = age
    }

    fun animateWhen(condition: Boolean, age: Int) = if (condition) startIfStopped(age) else stop()

    fun stop() {
        start = STOPPED
    }

    fun fastForward(ticks: Int, scale: Float) {
        if (started) start -= (ticks * scale).toInt()
    }

    /** Elapsed milliseconds at [age]. */
    fun elapsed(age: Float) = ((age - start) * 50.0f).toLong()

    companion object {
        const val STOPPED = Int.MIN_VALUE
    }
}
