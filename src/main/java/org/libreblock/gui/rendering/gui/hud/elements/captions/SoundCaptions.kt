/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.hud.elements.captions

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec

/** Sound caption list (spec ui/hud statement 70). Entries are never removed; only their played locations expire. */
class SoundCaptions<T> {
    val captions: MutableList<Caption<T>> = mutableListOf()

    val empty: Boolean
        @Synchronized get() = captions.all { it.locations.isEmpty() }

    @Synchronized
    fun play(text: T, location: Vec3d, range: Double, looping: Boolean, time: Long) {
        val caption = captions.find { it.text == text } ?: Caption(text, range, looping).also { captions += it }
        caption.locations.removeAll { it.location == location }
        caption.locations += Played(location, time)
    }

    /** Expires old locations and returns the drawn captions with their chosen location, in list order. */
    @Synchronized
    fun update(time: Long, notificationTime: Float, listener: Vec3d): List<Pair<Caption<T>, Played>> {
        val lifetime = HudSpec.captionLocationLifetime(notificationTime)
        val drawn: MutableList<Pair<Caption<T>, Played>> = mutableListOf()
        for (caption in captions) {
            caption.locations.removeAll { time - it.time > lifetime }
            if (caption.locations.isEmpty()) continue
            val chosen = caption.chosen(listener) ?: continue
            if (caption.range.isInfinite() || chosen.location.distance(listener) < caption.range) drawn += Pair(caption, chosen)
        }
        return drawn
    }

    data class Played(val location: Vec3d, val time: Long)

    class Caption<T>(val text: T, val range: Double, val looping: Boolean) {
        val locations: MutableList<Played> = mutableListOf()

        fun chosen(listener: Vec3d): Played? {
            locations.singleOrNull()?.let { return it }
            return locations.filter { it.location.distance(listener) < range }.maxWithOrNull(compareBy<Played> { it.time }.thenBy { it.location.distance(listener) })
        }
    }

    private companion object {
        fun Vec3d.distance(other: Vec3d): Double {
            val x = this.x - other.x
            val y = this.y - other.y
            val z = this.z - other.z
            return kotlin.math.sqrt(x * x + y * y + z * z)
        }
    }
}
