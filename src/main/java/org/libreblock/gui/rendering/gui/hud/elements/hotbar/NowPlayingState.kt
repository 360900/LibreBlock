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
package org.libreblock.gui.rendering.gui.hud.elements.hotbar

import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.protocol.network.session.play.tick.Ticks
import org.libreblock.protocol.network.session.play.tick.Ticks.Companion.ticks

/** Tick based timing and colour of the jukebox "Now Playing" action bar message. */
class NowPlayingState {
    var remaining: Ticks = 0.ticks
        private set

    val active get() = remaining > 0.ticks
    val alpha get() = (remaining.ticks * 255 / FADE_OUT_TICKS).coerceIn(0, 255) / 255.0f
    fun color(partial: Float): RGBColor = Companion.color(remaining.ticks - partial)

    fun show() {
        remaining = DURATION
    }

    fun hide() {
        remaining = 0.ticks
    }

    fun tick(): Boolean {
        if (!active) return false
        remaining--
        return active
    }

    /** Several client ticks at once. */
    fun elapse(ticks: Long) {
        remaining = (remaining.ticks - ticks).coerceAtLeast(0L).toInt().ticks
    }

    companion object {
        val DURATION = 60.ticks
        const val FADE_OUT_TICKS = 20
        const val HUE_CYCLE_TICKS = 50.0f
        const val SATURATION = 0.7f
        const val VALUE = 0.6f

        fun color(time: Float): RGBColor {
            return hsv((time / HUE_CYCLE_TICKS) % 1.0f, SATURATION, VALUE)
        }

        fun hsv(hue: Float, saturation: Float, value: Float): RGBColor {
            val color = (((hue % 1.0f) + 1.0f) % 1.0f) * 6.0f
            val sector = color.toInt()
            val fraction = color - sector
            val min = value * (1.0f - saturation)
            val falling = value * (1.0f - saturation * fraction)
            val rising = value * (1.0f - saturation * (1.0f - fraction))

            val (red, green, blue) = when (sector % 6) {
                0 -> Triple(value, rising, min)
                1 -> Triple(falling, value, min)
                2 -> Triple(min, value, rising)
                3 -> Triple(min, falling, value)
                4 -> Triple(rising, min, value)
                else -> Triple(value, min, falling)
            }
            return RGBColor(red, green, blue)
        }
    }
}
