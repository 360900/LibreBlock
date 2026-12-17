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

import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenBackground
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.pow

/** Title screen fade and resource reload overlay values (spec ui/title-loading, statements 4, 5, 12 and 14 to 19); the title layout and splash live in ScreenSpec.Title. */
object TitleSpec {
    var clock: () -> Long = { System.nanoTime() / 1_000_000L }
    fun millis() = clock()

    /** Real-time delta ticks of a frame gap (statement 4). */
    fun realTimeDelta(milliseconds: Long): Float {
        val delta = milliseconds / 50.0f
        return if (delta > 7.0f) 0.5f else delta
    }

    fun alphaFloor(opacity: Float) = floor(opacity * 255.0f).toInt()
    fun alphaCeil(opacity: Float) = ceil(opacity * 255.0f).toInt()

    data class Box(val x: Int, val y: Int, val width: Int, val height: Int)

    const val RELOAD_BLACK = 0xFF000000.toInt()

    /** LibreBlock draws the title's plain dark background instead of the studio's brand colour (statement 15). */
    fun reloadBackground(monochrome: Boolean) = if (monochrome) RELOAD_BLACK else ScreenBackground.PANORAMA_FALLBACK

    /** Logo geometry of the reload overlay; LibreBlock draws its cube icon in the middle instead of the two logo halves (statement 16). */
    class ReloadLogo(width: Int, height: Int) {
        val centerX = (width * 0.5).toInt()
        val centerY = (height * 0.5).toInt()
        val size = min(width * 0.75, height.toDouble()) * 0.25
        val halfHeight = (size * 0.5).toInt()
        val halfWidth = (size * 2.0).toInt()
        val left = Box(centerX - halfWidth, centerY - halfHeight, halfWidth, size.toInt())
        val right = Box(centerX, centerY - halfHeight, halfWidth, size.toInt())
    }

    fun reloadProgress(displayed: Float, actual: Float, delta: Float): Float {
        val step = 1.0f - 0.85f.pow(delta)
        return (displayed + step * (actual - displayed)).coerceIn(0.0f, 1.0f)
    }

    /** Progress bar of the reload overlay (statement 18). */
    class ReloadBar(width: Int, height: Int, halfWidth: Int, progress: Float) {
        val y = (height * 0.8325).toInt()
        val x0 = width / 2 - halfWidth
        val x1 = width / 2 + halfWidth
        val y0 = y - 5
        val y1 = y + 5
        val fill = ceil((x1 - x0 - 2) * progress).toInt()

        /** Inner fill, with the corners swapped like the rectangle filler does when the start exceeds the end (edge case 1). */
        val inner = Box(min(x0 + 2, x0 + fill), y0 + 2, abs(fill - 2), y1 - y0 - 4)
    }

    fun barAlpha(fadeOut: Float) = Math.round((1.0f - fadeOut.coerceIn(0.0f, 1.0f)) * 255.0f)
}
